package vn.ptit.snapvocab.user.service;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.domain.dto.user.UpdateProfileRequest;
import vn.ptit.snapvocab.user.domain.dto.user.UserDTO;
import vn.ptit.snapvocab.user.domain.mapper.UserMapper;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.shop.service.InventoryService;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;

/** Đọc user hiện tại, quản lý hồ sơ và chuẩn hóa dữ liệu user trả về cho app. */
@Service
@RequiredArgsConstructor
public class UserService {

	private final UserRepository userRepository;
	private final UserMapper userMapper;
	private final AvatarUrlService avatarUrlService;
	private final InventoryService inventoryService;

	/** Tra tài khoản đang đăng nhập theo thông tin xác thực của request. */
	public Optional<User> getCurrentUser() {
		return SecurityUtils.getCurrentUserLogin()
				.flatMap(userRepository::findOneWithAuthoritiesByEmailIgnoreCase);
	}

	/** Lấy ID user từ JWT hoặc tra lại qua email nếu token không có claim userId. */
	public Optional<Long> getCurrentUserId() {
		// Ưu tiên userId trong JWT. Nếu thiếu claim, thử tìm user theo email trong thông tin xác thực.
		return SecurityUtils.getCurrentUserId()
				.or(() -> getCurrentUser().map(User::getId));
	}

	/** Đọc hồ sơ theo email và dựng DTO dùng trên app. */
	public UserDTO getProfile(String email) {
		return toDto(findByEmail(email));
	}

	/** Áp dụng thay đổi hồ sơ rồi trả DTO đã cập nhật. */
	@Transactional
	public UserDTO updateProfile(String email, UpdateProfileRequest request) {
		User user = findByEmail(email);
		userMapper.partialUpdate(user, toDto(request));
		return toDto(userRepository.save(user));
	}

	/** Dựng DTO hồ sơ, đổi key ảnh sang URL và ghép các item cửa hàng đang trang bị. */
	public UserDTO toDto(User user) {
		UserDTO dto = userMapper.toDto(user);
		dto.setAvatarUrl(avatarUrlService.resolve(user.getAvatarUrl()));
		dto.setEquipped(inventoryService.getEquipped(user.getId()));
		dto.setActiveBooster(inventoryService.getActiveBooster(user.getId()));
		return dto;
	}

	private User findByEmail(String email) {
		return userRepository.findOneByEmailIgnoreCase(email)
				.orElseThrow(() -> new ResourceNotFoundException("User not found: " + email));
	}

	private UserDTO toDto(UpdateProfileRequest request) {
		return UserDTO.builder()
				.firstName(request.getFirstName())
				.lastName(request.getLastName())
				.bio(request.getBio())
				.build();
	}
}

