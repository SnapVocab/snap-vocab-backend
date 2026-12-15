package vn.ptit.snapvocab.audit.repository;

/** {@code actorId} rỗng khi tác nhân là hệ thống. */
public record ActorCount(Long actorId, String email, Long count) {
}
