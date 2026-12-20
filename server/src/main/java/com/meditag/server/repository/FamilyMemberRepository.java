package com.meditag.server.repository;

import com.meditag.server.domain.FamilyMember;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface FamilyMemberRepository extends JpaRepository<FamilyMember, String> {
    List<FamilyMember> findByUserIdOrderByJoinedAtAsc(String userId);
    Optional<FamilyMember> findByFamilyIdAndUserId(String familyId, String userId);
    boolean existsByFamilyIdAndUserId(String familyId, String userId);
}
