package vn.ptit.snapvocab.user.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.user.domain.User;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {

	// Dùng collation không phân biệt hoa thường để tìm email trên chỉ mục duy nhất.
	@EntityGraph(attributePaths = "authorities")
	@Query("SELECT u FROM User u WHERE u.email = :email")
	Optional<User> findOneWithAuthoritiesByEmailIgnoreCase(@Param("email") String email);

	@Query("SELECT u FROM User u WHERE u.email = :email")
	Optional<User> findOneByEmailIgnoreCase(@Param("email") String email);

	boolean existsByEmail(String email);

	long countByActivatedTrue();

	/** Khóa user trước khi thay đổi coin hoặc item để các lượt ghi của tài khoản được tuần tự. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT u FROM User u WHERE u.id = :id")
	Optional<User> findByIdForUpdate(@Param("id") Long id);
}

