package vn.ptit.snapvocab.vocab.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import org.springframework.stereotype.Component;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.vocab.domain.Schema;
import vn.ptit.snapvocab.vocab.domain.SchemaAttribute;
import vn.ptit.snapvocab.vocab.domain.SchemaAttributeGroup;
import vn.ptit.snapvocab.vocab.domain.Template;
import vn.ptit.snapvocab.vocab.domain.TemplateElement;
import vn.ptit.snapvocab.vocab.domain.TemplateField;
import vn.ptit.snapvocab.vocab.repository.SchemaAttributeGroupRepository;
import vn.ptit.snapvocab.vocab.repository.SchemaRepository;
import vn.ptit.snapvocab.vocab.repository.TemplateRepository;

/**
 * Copies a learner's schema for another learner: attribute groups, attributes and every template with its layout.
 * The maps tell the caller which copy stands for which original, so card values and active templates can follow.
 * A template keeps its code, so a Template Builder template ({@code TPL_}) shows in the new owner's library too.
 */
@Component
public class SchemaCopier {

	/** The saved copy and, per original id, what replaced it. */
	public record Copy(Schema schema, Map<Long, SchemaAttributeGroup> groups, Map<Long, SchemaAttribute> attributes,
			Map<Long, Template> templates) {
	}

	private final SchemaRepository schemaRepository;
	private final SchemaAttributeGroupRepository groupRepository;
	private final TemplateRepository templateRepository;

	public SchemaCopier(SchemaRepository schemaRepository, SchemaAttributeGroupRepository groupRepository,
			TemplateRepository templateRepository) {
		this.schemaRepository = schemaRepository;
		this.groupRepository = groupRepository;
		this.templateRepository = templateRepository;
	}

	public Copy copy(Schema source, User owner) {
		Schema copy = Schema.builder()
				.code(null)
				.isSystem(false)
				.user(owner)
				.name(source.getName())
				.description(source.getDescription())
				.attributeGroups(new LinkedHashSet<>())
				.templates(new ArrayList<>())
				.build();

		Map<Long, SchemaAttributeGroup> groups = new HashMap<>();
		Map<Long, SchemaAttribute> attributes = new HashMap<>();
		for (SchemaAttributeGroup oldGroup : groupRepository.findBySchemaIdWithAttributes(source.getId())) {
			SchemaAttributeGroup group = SchemaAttributeGroup.builder()
					.schema(copy)
					.name(oldGroup.getName())
					.label(oldGroup.getLabel())
					.multiple(oldGroup.isMultiple())
					.position(oldGroup.getPosition())
					.attributes(new ArrayList<>())
					.build();
			if (oldGroup.getAttributes() != null) {
				for (SchemaAttribute oldAttr : oldGroup.getAttributes()) {
					SchemaAttribute attr = SchemaAttribute.builder()
							.group(group)
							.name(oldAttr.getName())
							.label(oldAttr.getLabel())
							.dataType(oldAttr.getDataType())
							.required(oldAttr.isRequired())
							.position(oldAttr.getPosition())
							.build();
					group.getAttributes().add(attr);
					attributes.put(oldAttr.getId(), attr);
				}
			}
			copy.getAttributeGroups().add(group);
			groups.put(oldGroup.getId(), group);
		}

		Map<Long, Template> templates = new HashMap<>();
		for (Template oldTemplate : templateRepository.findBySchemaId(source.getId())) {
			Template template = Template.builder()
					.schema(copy)
					.code(oldTemplate.getCode())
					.name(oldTemplate.getName())
					.isDefault(oldTemplate.isDefault())
					.elements(new ArrayList<>())
					.build();
			for (TemplateElement oldElement : oldTemplate.getElements()) {
				TemplateElement element = TemplateElement.builder()
						.template(template)
						.position(oldElement.getPosition())
						.type(oldElement.getType())
						.side(oldElement.getSide())
						.sectionLabel(oldElement.getSectionLabel())
						.repeatable(oldElement.getRepeatable())
						.build();
				TemplateField oldField = oldElement.getField();
				if (oldField != null) {
					SchemaAttribute oldAttr = oldField.getSchemaAttribute();
					element.setField(TemplateField.builder()
							.element(element)
							.schemaAttribute(oldAttr == null ? null : attributes.get(oldAttr.getId()))
							.semanticRole(oldField.getSemanticRole())
							.fieldLabel(oldField.getFieldLabel())
							.hideIfEmpty(oldField.isHideIfEmpty())
							.audioAction(oldField.isAudioAction())
							.fontSize(oldField.getFontSize())
							.alignment(oldField.getAlignment())
							.color(oldField.getColor())
							.hidden(oldField.isHidden())
							.build());
				}
				template.getElements().add(element);
			}
			copy.getTemplates().add(template);
			templates.put(oldTemplate.getId(), template);
		}

		return new Copy(schemaRepository.save(copy), groups, attributes, templates);
	}

	/** The copy of a topic's active template, or null when it had none. */
	public static Template templateFor(Copy copy, Template original) {
		return original == null ? null : copy.templates().get(original.getId());
	}
}
