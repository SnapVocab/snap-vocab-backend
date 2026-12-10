package vn.ptit.snapvocab.scan.domain.enumeration;

import java.util.EnumSet;
import java.util.Set;

public enum ScanStatus {
	PENDING,
	PROCESSING,
	DONE,
	FAILED;

	/** Các trạng thái dùng để đếm quota ngày. Job FAILED không tính lượt. */
	public static final Set<ScanStatus> COUNTED = EnumSet.of(PENDING, PROCESSING, DONE);

	/** Các trạng thái đang xử lý. Sweeper có thể chốt FAILED khi job quá thời hạn. */
	public static final Set<ScanStatus> ACTIVE = EnumSet.of(PENDING, PROCESSING);
}

