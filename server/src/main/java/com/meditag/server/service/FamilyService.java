package com.meditag.server.service;

import com.meditag.server.domain.Family;
import com.meditag.server.domain.FamilyMember;
import com.meditag.server.dto.FamilyView;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.FamilyMemberRepository;
import com.meditag.server.repository.FamilyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** 家庭：创建、列表、成员校验。用户与家庭为多对多。 */
@Service
@RequiredArgsConstructor
public class FamilyService {

    private final FamilyRepository familyRepository;
    private final FamilyMemberRepository memberRepository;
    private final Clock clock;

    @Transactional
    public Family create(String userId, String name) {
        Instant now = clock.instant();
        String familyName = (name == null || name.isBlank()) ? "我的家" : name.trim();
        Family family = familyRepository.save(Family.builder()
                .id(UUID.randomUUID().toString())
                .name(familyName)
                .createdByUserId(userId)
                .createdAt(now)
                .build());
        memberRepository.save(FamilyMember.builder()
                .id(UUID.randomUUID().toString())
                .familyId(family.getId())
                .userId(userId)
                .joinedAt(now)
                .build());
        return family;
    }

    @Transactional(readOnly = true)
    public List<FamilyView> listForUser(String userId) {
        return memberRepository.findByUserIdOrderByJoinedAtAsc(userId).stream()
                .map(m -> familyRepository.findById(m.getFamilyId()).orElse(null))
                .filter(f -> f != null)
                .map(FamilyView::of)
                .toList();
    }

    /** 成员校验：非成员统一 404，避免暴露家庭是否存在。 */
    @Transactional(readOnly = true)
    public void requireMember(String userId, String familyId) {
        if (!memberRepository.existsByFamilyIdAndUserId(familyId, userId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "家庭不存在");
        }
    }

    @Transactional(readOnly = true)
    public Family requireFamily(String userId, String familyId) {
        requireMember(userId, familyId);
        return familyRepository.findById(familyId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "家庭不存在"));
    }

    /** 会话未持有有效家庭时，回退到用户所属第一个家庭。 */
    @Transactional(readOnly = true)
    public String firstFamilyId(String userId) {
        return memberRepository.findByUserIdOrderByJoinedAtAsc(userId).stream()
                .findFirst().map(FamilyMember::getFamilyId).orElse(null);
    }
}
