package vn.ptit.snapvocab.vocab.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.vocab.domain.Schema;
import vn.ptit.snapvocab.vocab.domain.SchemaAttribute;
import vn.ptit.snapvocab.vocab.domain.SchemaAttributeGroup;
import vn.ptit.snapvocab.vocab.domain.Template;
import vn.ptit.snapvocab.vocab.domain.TemplateElement;
import vn.ptit.snapvocab.vocab.domain.TemplateField;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.vocab.domain.dto.template.CreateTemplateDTO;
import vn.ptit.snapvocab.vocab.domain.dto.template.MyTemplateDTO;
import vn.ptit.snapvocab.vocab.domain.dto.template.TemplateDTO;
import vn.ptit.snapvocab.vocab.domain.dto.topic.CreateSchemaDTO;
import vn.ptit.snapvocab.vocab.domain.dto.topic.SchemaDTO;
import vn.ptit.snapvocab.vocab.domain.enumeration.CardSide;
import vn.ptit.snapvocab.vocab.domain.enumeration.DataType;
import vn.ptit.snapvocab.vocab.domain.enumeration.SemanticRole;
import vn.ptit.snapvocab.vocab.domain.enumeration.TemplateElementType;
import vn.ptit.snapvocab.vocab.domain.mapper.SchemaMapper;
import vn.ptit.snapvocab.vocab.domain.mapper.TemplateMapper;
import vn.ptit.snapvocab.vocab.repository.SchemaAttributeGroupRepository;
import vn.ptit.snapvocab.vocab.repository.SchemaRepository;
import vn.ptit.snapvocab.vocab.repository.TemplateFieldRepository;
import vn.ptit.snapvocab.vocab.repository.TemplateRepository;
import vn.ptit.snapvocab.vocab.repository.TopicItemAttributeValueRepository;
import vn.ptit.snapvocab.vocab.repository.TopicRepository;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.security.AuthoritiesConstants;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.common.exception.BadRequestAlertException;
import vn.ptit.snapvocab.common.exception.ResourceAlreadyExistException;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;

/** Quản lý cấu trúc dữ liệu thẻ và các template dùng để hiển thị dữ liệu đó. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
@Slf4j
public class SchemaService {

	private final SchemaRepository schemaRepository;
	private final TopicRepository topicRepository;
	private final SchemaAttributeGroupRepository schemaAttributeGroupRepository;

	private final TopicItemAttributeValueRepository topicItemAttributeValueRepository;
	private final TemplateFieldRepository templateFieldRepository;
	private final TemplateRepository templateRepository;
	private final UserRepository userRepository;
	private final SchemaMapper schemaMapper;
	private final TemplateMapper templateMapper;

	/** Tạo schema từ các nhóm và trường được khai báo trong request. */
	@Transactional
	public SchemaDTO createSchema(CreateSchemaDTO createSchemaDTO, Long userId) {
		log.info("Creating new independent schema: {} for userId: {}", createSchemaDTO.getName(), userId);

		Schema schema = this.schemaMapper.toEntity(createSchemaDTO);
		if (userId != null) {
			User user = this.userRepository.findById(userId).orElse(null);
			schema.setUser(user);
		}
		schema.setIsSystem(false);
		Schema saved = this.schemaRepository.save(schema);

		return getSchemaById(saved.getId(), userId);
	}

	/** Tạo schema từ các nhóm và trường được khai báo trong request. */
	@Transactional
	public SchemaDTO createSchema(CreateSchemaDTO createSchemaDTO) {
		return createSchema(createSchemaDTO, null);
	}

	/** Đọc schema theo ID qua luồng kiểm tra quyền truy cập. */
	public SchemaDTO getSchemaById(Long schemaId, Long userId) {
		log.info("Fetching schema by id: {} for userId: {}", schemaId, userId);
		Schema schema = this.schemaRepository.findById(schemaId)
				.orElseThrow(() -> new ResourceNotFoundException("Schema not found with id: " + schemaId));

		validateSchemaAccess(schema, userId);

		List<SchemaAttributeGroup> groups = this.schemaAttributeGroupRepository.findBySchemaIdWithAttributes(schemaId);
		return this.schemaMapper.toDto(schema, groups);
	}

	/** Đọc schema theo ID qua luồng kiểm tra quyền truy cập. */
	public SchemaDTO getSchemaById(Long schemaId) {
		return getSchemaById(schemaId, null);
	}

	/** Liệt kê schema mà người gọi có thể sử dụng. */
	public List<SchemaDTO> getAllSchemas(Long userId) {
		log.info("Fetching accessible schemas for userId: {}", userId);
		boolean isAdmin = SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN);
		List<Schema> schemas;
		if (isAdmin) {
			schemas = this.schemaRepository.findAll();
		} else if (userId != null) {
			schemas = this.schemaRepository.findAccessibleSchemas(userId);
		} else {
			schemas = this.schemaRepository.findByIsSystemTrue();
		}
		return schemas.stream()
				.map(schema -> {
					List<SchemaAttributeGroup> groups = this.schemaAttributeGroupRepository
							.findBySchemaIdWithAttributes(schema.getId());
					return this.schemaMapper.toDto(schema, groups);
				})
				.toList();
	}

	/** Liệt kê schema mà người gọi có thể sử dụng. */
	public List<SchemaDTO> getAllSchemas() {
		return getAllSchemas(null);
	}

	/** Kiểm tra quyền sửa rồi cập nhật cấu trúc schema và các ràng buộc liên quan. */
	@Transactional
	public SchemaDTO updateSchema(Long schemaId, CreateSchemaDTO createSchemaDTO, Long userId) {
		log.info("Updating schema with id: {} by userId: {}", schemaId, userId);
		Schema schema = this.schemaRepository.findById(schemaId)
				.orElseThrow(() -> new ResourceNotFoundException("Schema not found with id: " + schemaId));

		validateSchemaModification(schema, userId);

		// Kiểm tra các attribute đang được dùng trước khi áp dụng yêu cầu xóa trường.
		List<SchemaAttributeGroup> existingGroups = this.schemaAttributeGroupRepository
				.findBySchemaIdWithAttributes(schemaId);
		Set<String> newGroupAttrKeys = new HashSet<>();
		if (createSchemaDTO.getSchemaGroups() != null) {
			for (var g : createSchemaDTO.getSchemaGroups()) {
				if (g.getAttributes() != null) {
					for (var a : g.getAttributes()) {
						newGroupAttrKeys
								.add(g.getName().trim().toLowerCase() + "::" + a.getName().trim().toLowerCase());
					}
				}
			}
		}

		for (SchemaAttributeGroup eg : existingGroups) {
			if (eg.getAttributes() != null) {
				for (SchemaAttribute ea : eg.getAttributes()) {
					String key = eg.getName().trim().toLowerCase() + "::" + ea.getName().trim().toLowerCase();
					if (!newGroupAttrKeys.contains(key)) {
						long valueCount = this.topicItemAttributeValueRepository.countByAttributeId(ea.getId());
						long templateCount = this.templateFieldRepository.countBySchemaAttributeId(ea.getId());
						if (valueCount > 0 || templateCount > 0) {
							throw new IllegalStateException(
									"Cannot delete attribute '" + ea.getName() + "' because it is currently used by "
											+ valueCount + " vocabulary item(s) and " + templateCount
											+ " template field(s). Please fork the schema for your topic to customize it independently.");
						}
					}
				}
			}
		}

		this.schemaMapper.updateEntityFromDto(createSchemaDTO, schema);
		Schema updated = this.schemaRepository.save(schema);

		return getSchemaById(updated.getId(), userId);
	}

	/** Kiểm tra quyền sửa rồi cập nhật cấu trúc schema và các ràng buộc liên quan. */
	@Transactional
	public SchemaDTO updateSchema(Long schemaId, CreateSchemaDTO createSchemaDTO) {
		return updateSchema(schemaId, createSchemaDTO, null);
	}

	/** Kiểm tra quyền và các ràng buộc trước khi xóa schema. */
	@Transactional
	public void deleteSchema(Long schemaId, Long userId) {
		log.info("Deleting schema with id: {} by userId: {}", schemaId, userId);
		Schema schema = this.schemaRepository.findById(schemaId)
				.orElseThrow(() -> new ResourceNotFoundException("Schema not found with id: " + schemaId));

		validateSchemaModification(schema, userId);

		long assignedCount = this.topicRepository.countBySchemaId(schemaId);

		if (assignedCount > 0) {
			throw new IllegalStateException(
					"Cannot delete schema because it is currently assigned to " + assignedCount
							+ " topic(s). Fork or reassign those topics first.");
		}

		this.schemaRepository.delete(schema);
	}

	/** Kiểm tra quyền và các ràng buộc trước khi xóa schema. */
	@Transactional
	public void deleteSchema(Long schemaId) {
		deleteSchema(schemaId, null);
	}

	/** Mã lỗi khi template vẫn được một topic dùng để hiển thị. */
	public static final String TEMPLATE_IN_USE = "TEMPLATE_IN_USE";

	/** Mã lỗi khi field trỏ tới attribute không thuộc schema và thiếu tên để tạo trường mới. */
	public static final String UNKNOWN_ATTRIBUTE = "UNKNOWN_ATTRIBUTE";

	/**
	 * Mỗi user có một bản sao cho mỗi schema nguồn. Template do họ tự thiết kế dùng cùng bản sao này.
	 * Topic chỉ dùng template thuộc schema nó đang gắn.
	 */
	static String personalCopyCode(Long userId, Long baseSchemaId) {
		return "CUSTOM_" + userId + "_BASE_" + baseSchemaId;
	}

	/** Tạo template từ schema có thể truy cập. Dùng bản sao cá nhân nếu schema nguồn thuộc bên khác. */
	@Transactional
	public TemplateDTO createTemplate(Long schemaId, CreateTemplateDTO dto, Long userId) {
		// Tìm schema nguồn rồi gắn các field của template với attribute của schema sẽ dùng.
		log.info("Creating new template '{}' on schema {} for userId {}", dto.getName(), schemaId, userId);
		if (userId == null) {
			throw new AccessDeniedException("Authentication required to create a template");
		}

		Schema baseSchema = this.schemaRepository.findById(schemaId)
				.orElseThrow(() -> new ResourceNotFoundException("Schema not found with id: " + schemaId));
		validateSchemaAccess(baseSchema, userId);

		User currentUser = this.userRepository.findById(userId)
				.orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

		List<SchemaAttributeGroup> baseGroups = this.schemaAttributeGroupRepository
				.findBySchemaIdWithAttributes(baseSchema.getId());

		Schema targetSchema;
		List<SchemaAttributeGroup> targetGroups;
		Map<Long, SchemaAttribute> oldAttrToNewAttr = new HashMap<>();

		// Dùng schema hiện tại nếu user là chủ. Với schema dùng chung, tìm hoặc tạo bản sao riêng cho user.
		if (owns(baseSchema, userId)) {
			targetSchema = baseSchema;
			targetGroups = new ArrayList<>(baseGroups);
		} else {
			String code = personalCopyCode(userId, baseSchema.getId());
			Optional<Schema> existingCopy = this.schemaRepository.findByCode(code).filter(s -> owns(s, userId));
			if (existingCopy.isPresent()) {
				targetSchema = existingCopy.get();
				targetGroups = new ArrayList<>(this.schemaAttributeGroupRepository
						.findBySchemaIdWithAttributes(targetSchema.getId()));
				mapAttributesByName(baseGroups, targetGroups, oldAttrToNewAttr);
			} else {
				targetSchema = this.schemaRepository.saveAndFlush(
						cloneSchema(baseSchema, baseGroups, currentUser, code, oldAttrToNewAttr));
				targetGroups = new ArrayList<>(targetSchema.getAttributeGroups());
			}
		}

		Template source = dto.getSourceTemplateId() == null
				? templateRepository.findBySchemaIdAndIsDefaultTrue(schemaId).orElse(null)
				: templateRepository.findById(dto.getSourceTemplateId())
						.filter(t -> schemaId.equals(t.getSchema().getId()))
						.orElseThrow(() -> new BadRequestAlertException("Source template does not belong to this schema"));
		List<HiddenBinding> bindings = hiddenBindings(source);
		List<Template> schemaTemplates = this.templateRepository.findBySchemaId(targetSchema.getId());
		boolean makeDefault = Boolean.TRUE.equals(dto.getIsDefault()) || schemaTemplates.isEmpty();
		if (makeDefault) {
			for (Template existing : schemaTemplates) {
				if (existing.isDefault()) {
					existing.setIsDefault(false);
					this.templateRepository.save(existing);
				}
			}
		}

		Template template = Template.builder()
				.schema(targetSchema)
				.code("TPL_" + System.currentTimeMillis())
				.name(dto.getName().trim())
				.isDefault(makeDefault)
				.elements(new ArrayList<>())
				.build();

		if (applyElements(template, dto.getElements(), targetSchema, targetGroups, oldAttrToNewAttr)) {
			this.schemaRepository.saveAndFlush(targetSchema);
		}

		appendHiddenBindings(template, bindings, targetGroups);
		Template saved = this.templateRepository.save(template);
		log.info("Created template {} on schema {} for userId {}", saved.getId(), targetSchema.getId(), userId);
		return this.templateMapper.toDto(saved);
	}

	/**
	 * Sửa trực tiếp template cá nhân, nên các topic đang dùng nó đọc bố cục mới ở lần tải sau.
	 * Với mẫu hệ thống, client cung cấp lựa chọn lưu thành mẫu mới.
	 */
	@Transactional
	public TemplateDTO updateTemplate(Long schemaId, Long templateId, CreateTemplateDTO dto, Long userId) {
		Template template = ownedTemplate(schemaId, templateId, userId);
		Schema schema = template.getSchema();

		List<SchemaAttributeGroup> groups = new ArrayList<>(
				this.schemaAttributeGroupRepository.findBySchemaIdWithAttributes(schema.getId()));
		List<HiddenBinding> bindings = hiddenBindings(template);
		template.setName(dto.getName().trim());
		template.getElements().clear();
		// Xóa phần tử cũ trước khi tạo lại vì danh sách mới dùng lại các vị trí cũ.
		this.templateRepository.saveAndFlush(template);

		if (applyElements(template, dto.getElements(), schema, groups, new HashMap<>())) {
			this.schemaRepository.saveAndFlush(schema);
		}

		appendHiddenBindings(template, bindings, groups);
		Template saved = this.templateRepository.saveAndFlush(template);
		// Cập nhật thời điểm sửa để mẫu xuất hiện đầu danh sách kể cả khi chỉ đổi field.
		this.templateRepository.touch(saved.getId(), Instant.now());
		log.info("Updated template {} on schema {} for userId {}", saved.getId(), schema.getId(), userId);
		return this.templateMapper.toDto(saved);
	}

	/** Chỉ xóa template chưa được topic nào dùng để các topic còn giữ bố cục thẻ. */
	@Transactional
	public void deleteTemplate(Long schemaId, Long templateId, Long userId) {
		Template template = ownedTemplate(schemaId, templateId, userId);
		if (this.topicRepository.countByActiveTemplateId(templateId) > 0) {
			throw new ResourceAlreadyExistException(TEMPLATE_IN_USE);
		}
		this.templateRepository.delete(template);
		log.info("Deleted template {} for userId {}", templateId, userId);
	}

	/**
	 * Lấy mẫu user tự thiết kế có mã {@code TPL_}, mới sửa trước, kèm số topic đang dùng.
	 * Bỏ các mẫu được sao chép tự động khi tách schema cho một topic.
	 */
	public List<MyTemplateDTO> getMyTemplates(Long userId) {
		if (userId == null) {
			throw new AccessDeniedException("Authentication required");
		}
		List<Template> templates = this.templateRepository.findLibraryTemplates(userId);
		Map<Long, Long> usage = new HashMap<>();
		if (!templates.isEmpty()) {
			for (Object[] row : this.topicRepository.countByActiveTemplateIds(
					templates.stream().map(Template::getId).toList())) {
				usage.put((Long) row[0], (Long) row[1]);
			}
		}
		return templates.stream().map(template -> new MyTemplateDTO(
				template.getId(),
				template.getSchema().getId(),
				template.getName(),
				usage.getOrDefault(template.getId(), 0L),
				fieldLabels(template, CardSide.FRONT),
				fieldLabels(template, CardSide.BACK),
				template.getUpdatedAt())).toList();
	}

	private static List<String> fieldLabels(Template template, CardSide side) {
		return template.getElements().stream()
				.filter(element -> element.getType() == TemplateElementType.FIELD && element.getField() != null
						&& !element.getField().isHidden() && element.getSide() == side)
				.map(element -> {
					TemplateField field = element.getField();
					if (field.getFieldLabel() != null && !field.getFieldLabel().isBlank()) {
						return field.getFieldLabel();
					}
					return field.getSchemaAttribute() == null ? "" : field.getSchemaAttribute().getLabel();
				})
				.filter(label -> label != null && !label.isBlank())
				.toList();
	}

	private Template ownedTemplate(Long schemaId, Long templateId, Long userId) {
		if (userId == null) {
			throw new AccessDeniedException("Authentication required");
		}
		Template template = this.templateRepository.findById(templateId)
				.filter(t -> t.getSchema() != null && t.getSchema().getId().equals(schemaId))
				.orElseThrow(() -> new ResourceNotFoundException(
						"Template " + templateId + " not found on schema " + schemaId));
		if (!owns(template.getSchema(), userId)) {
			throw new AccessDeniedException("Only the owner can change this template; save it as a new one instead");
		}
		return template;
	}

	private static boolean owns(Schema schema, Long userId) {
		return !schema.isSystem() && schema.getUser() != null && schema.getUser().getId().equals(userId);
	}

	private static Schema cloneSchema(Schema baseSchema, List<SchemaAttributeGroup> baseGroups, User owner, String code,
			Map<Long, SchemaAttribute> oldAttrToNewAttr) {
		Schema cloned = Schema.builder()
				.code(code)
				.isSystem(false)
				.user(owner)
				.name(baseSchema.getName())
				.description(baseSchema.getDescription())
				.attributeGroups(new LinkedHashSet<>())
				.templates(new ArrayList<>())
				.build();

		for (SchemaAttributeGroup oldGroup : baseGroups) {
			SchemaAttributeGroup newGroup = SchemaAttributeGroup.builder()
					.schema(cloned)
					.name(oldGroup.getName())
					.label(oldGroup.getLabel())
					.multiple(oldGroup.isMultiple())
					.position(oldGroup.getPosition())
					.attributes(new ArrayList<>())
					.build();
			if (oldGroup.getAttributes() != null) {
				for (SchemaAttribute oldAttr : oldGroup.getAttributes()) {
					SchemaAttribute newAttr = SchemaAttribute.builder()
							.group(newGroup)
							.name(oldAttr.getName())
							.label(oldAttr.getLabel())
							.dataType(oldAttr.getDataType())
							.required(oldAttr.isRequired())
							.position(oldAttr.getPosition())
							.build();
					newGroup.getAttributes().add(newAttr);
					if (oldAttr.getId() != null) {
						oldAttrToNewAttr.put(oldAttr.getId(), newAttr);
					}
				}
			}
			cloned.getAttributeGroups().add(newGroup);
		}
		return cloned;
	}

	/** Ghép ID trường nguồn với ID trường bản sao qua tên nhóm và tên trường. */
	private static void mapAttributesByName(List<SchemaAttributeGroup> baseGroups, List<SchemaAttributeGroup> copyGroups,
			Map<Long, SchemaAttribute> oldAttrToNewAttr) {
		Map<String, SchemaAttribute> copyByKey = new HashMap<>();
		for (SchemaAttributeGroup group : copyGroups) {
			if (group.getAttributes() != null) {
				for (SchemaAttribute attr : group.getAttributes()) {
					copyByKey.put(attributeKey(group, attr), attr);
				}
			}
		}
		for (SchemaAttributeGroup group : baseGroups) {
			if (group.getAttributes() != null) {
				for (SchemaAttribute attr : group.getAttributes()) {
					SchemaAttribute copy = copyByKey.get(attributeKey(group, attr));
					if (copy != null && attr.getId() != null) {
						oldAttrToNewAttr.put(attr.getId(), copy);
					}
				}
			}
		}
	}

	private record HiddenBinding(String attributeKey, SemanticRole role, CardSide side) {}

	private static List<HiddenBinding> readHiddenBindings(Template source) {
		return source.getElements().stream()
				.filter(e -> e.getField() != null && e.getField().isHidden())
				.map(e -> {
					TemplateField field = e.getField();
					SchemaAttribute attr = field.getSchemaAttribute();
					return new HiddenBinding(attributeKey(attr.getGroup(), attr), field.getSemanticRole(), e.getSide());
				}).toList();
	}

	private List<HiddenBinding> hiddenBindings(Template source) {
		if (source == null) {
			return List.of();
		}
		List<HiddenBinding> bindings = readHiddenBindings(source);
		Schema schema = source.getSchema();
		// Older Builder versions discarded all hidden fields. Only restore from the identifiable
		// personal copy of DEFAULT_ENGLISH; unrelated custom schemas have no reliable ancestor.
		if (!bindings.isEmpty() || schema.getUser() == null || source.getCode() == null
				|| !source.getCode().startsWith("TPL_")) {
			return bindings;
		}
		return schemaRepository.findByCode("DEFAULT_ENGLISH")
				.filter(base -> personalCopyCode(schema.getUser().getId(), base.getId()).equals(schema.getCode()))
				.flatMap(base -> templateRepository.findBySchemaIdAndIsDefaultTrue(base.getId()))
				.map(SchemaService::readHiddenBindings).orElse(bindings);
	}

	private static void appendHiddenBindings(Template template, List<HiddenBinding> bindings,
			List<SchemaAttributeGroup> groups) {
		Map<String, SchemaAttribute> attributes = new HashMap<>();
		for (SchemaAttributeGroup group : groups) {
			for (SchemaAttribute attr : group.getAttributes()) {
				attributes.put(attributeKey(group, attr), attr);
			}
		}
		int position = template.getElements().stream().mapToInt(TemplateElement::getPosition).max().orElse(-1) + 1;
		for (HiddenBinding binding : bindings) {
			SchemaAttribute attr = attributes.get(binding.attributeKey());
			if (attr == null) {
				continue;
			}
			// Keep the binding even when the same attribute is visible today: removing that
			// visible field on a later edit must not break Quiz. An explicit singleton on
			// another attribute takes precedence over the inherited binding.
			boolean skipBinding = template.getElements().stream().map(TemplateElement::getField)
					.filter(java.util.Objects::nonNull).filter(f -> f.getSemanticRole() == binding.role())
					.anyMatch(f -> f.getSchemaAttribute() == attr ? f.isHidden()
							: binding.role() != SemanticRole.EXAMPLE_SENTENCE);
			if (!skipBinding) {
				TemplateElement element = TemplateElement.builder().position(position++).side(binding.side())
						.type(TemplateElementType.FIELD).build();
				element.setField(TemplateField.builder().element(element).schemaAttribute(attr)
						.semanticRole(binding.role()).fieldLabel(attr.getLabel()).hidden(true).hideIfEmpty(true).build());
				template.addElement(element);
			}
		}
	}

	private static String attributeKey(SchemaAttributeGroup group, SchemaAttribute attr) {
		return (group.getName() + "/" + attr.getName()).toLowerCase(Locale.ROOT);
	}

	/**
	 * Dựng phần tử template từ request. Field mới có tên hợp lệ có thể thêm attribute vào schema.
	 * Trả trạng thái cho biết schema có thêm attribute hay không.
	 */
	private static boolean applyElements(Template template, List<CreateTemplateDTO.CreateTemplateElementDTO> elements,
			Schema targetSchema, List<SchemaAttributeGroup> targetGroups, Map<Long, SchemaAttribute> oldAttrToNewAttr) {
		Map<Long, SchemaAttribute> attrById = new HashMap<>();
		Map<String, SchemaAttribute> attrByName = new HashMap<>();
		for (SchemaAttributeGroup group : targetGroups) {
			if (group.getAttributes() != null) {
				for (SchemaAttribute attr : group.getAttributes()) {
					if (attr.getId() != null) {
						attrById.put(attr.getId(), attr);
					}
					if (attr.getName() != null) {
						attrByName.put(attr.getName().trim().toLowerCase(Locale.ROOT), attr);
					}
				}
			}
		}

		SchemaAttributeGroup customTargetGroup = targetGroups.isEmpty() ? null : targetGroups.get(0);
		boolean addedCustomAttributes = false;
		int pos = 0;

		for (CreateTemplateDTO.CreateTemplateElementDTO elDto : elements) {
			TemplateElement element = TemplateElement.builder()
					.template(template)
					.position(pos++)
					.type(elDto.getType())
					.side(elDto.getSide())
					.sectionLabel(elDto.getSectionLabel())
					.repeatable(Boolean.TRUE.equals(elDto.getRepeatable()))
					.build();

			if (elDto.getType() == TemplateElementType.FIELD) {
				CreateTemplateDTO.CreateTemplateFieldDTO fDto = elDto.getField();
				if (fDto == null) {
					continue;
				}
				SchemaAttribute resolvedAttr = null;
				if (fDto.getSchemaAttributeId() != null) {
					resolvedAttr = oldAttrToNewAttr.get(fDto.getSchemaAttributeId());
					if (resolvedAttr == null) {
						resolvedAttr = attrById.get(fDto.getSchemaAttributeId());
					}
				}
				if (resolvedAttr == null && fDto.getAttributeName() != null && !fDto.getAttributeName().isBlank()) {
					resolvedAttr = attrByName.get(fDto.getAttributeName().trim().toLowerCase(Locale.ROOT));
				}
				if (resolvedAttr == null && (fDto.getAttributeName() == null || fDto.getAttributeName().isBlank())) {
					// Từ chối ID cũ hoặc thuộc schema khác khi request thiếu thông tin để tạo trường mới.
					// Tránh tự tạo thêm một trường Từ vựng trùng trên form nhập.
					throw new BadRequestAlertException(UNKNOWN_ATTRIBUTE);
				}
				if (resolvedAttr == null) {
					// Thêm attribute do user tạo trong trình thiết kế template rồi liên kết với field.
					if (customTargetGroup == null) {
						customTargetGroup = SchemaAttributeGroup.builder()
								.schema(targetSchema)
								.name("custom")
								.label("Custom")
								.multiple(false)
								.position((short) 0)
								.attributes(new ArrayList<>())
								.build();
						targetSchema.getAttributeGroups().add(customTargetGroup);
						targetGroups.add(customTargetGroup);
					}
					String attrName = (fDto.getAttributeName() != null && !fDto.getAttributeName().isBlank())
							? fDto.getAttributeName().trim()
							: "custom_field_" + pos;
					String attrLabel = (fDto.getFieldLabel() != null && !fDto.getFieldLabel().isBlank())
							? fDto.getFieldLabel().trim()
							: attrName;
					resolvedAttr = SchemaAttribute.builder()
							.group(customTargetGroup)
							.name(attrName)
							.label(attrLabel)
							.dataType(fDto.getDataType() != null ? fDto.getDataType() : DataType.TEXT)
							.required(Boolean.TRUE.equals(fDto.getRequired()))
							.position((short) customTargetGroup.getAttributes().size())
							.build();
					customTargetGroup.getAttributes().add(resolvedAttr);
					attrByName.put(attrName.toLowerCase(Locale.ROOT), resolvedAttr);
					addedCustomAttributes = true;
				}

				TemplateField field = TemplateField.builder()
						.element(element)
						.schemaAttribute(resolvedAttr)
						.semanticRole(fDto.getSemanticRole())
						.fieldLabel(fDto.getFieldLabel())
						.hideIfEmpty(fDto.isHideIfEmpty())
						.audioAction(fDto.isAudioAction())
						.fontSize(fDto.getFontSize())
						.alignment(fDto.getAlignment())
						.color(fDto.getColor())
						.hidden(false)
						.build();
				element.setField(field);
			}

			template.addElement(element);
		}
		return addedCustomAttributes;
	}

	private void validateSchemaAccess(Schema schema, Long userId) {
		if (schema.isSystem() || schema.getUser() == null) {
			return; // Schema hệ thống và mẫu công khai cho phép truy cập dùng chung.
		}
		boolean isAdmin = SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN);
		if (isAdmin) {
			return;
		}
		if (userId == null || !schema.getUser().getId().equals(userId)) {
			throw new AccessDeniedException("You do not have permission to access this schema");
		}
	}

	private void validateSchemaModification(Schema schema, Long userId) {
		boolean isAdmin = SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN);
		if (schema.isSystem() || schema.getUser() == null) {
			if (!isAdmin) {
				throw new AccessDeniedException("Only administrators can modify or delete system schemas");
			}
			return;
		}
		if (!isAdmin && (userId == null || !schema.getUser().getId().equals(userId))) {
			throw new AccessDeniedException("You do not have permission to modify or delete this schema");
		}
	}
}

