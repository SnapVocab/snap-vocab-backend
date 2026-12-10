package vn.ptit.snapvocab.badge.domain.dto;

import java.util.List;

/** Body chứa các ID huy hiệu vừa xem. BadgeService kiểm tra giới hạn và quyền sở hữu. */
public record SeenBadgesRequest(List<Long> badgeIds) {
}
