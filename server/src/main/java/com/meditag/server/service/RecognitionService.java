package com.meditag.server.service;

import com.meditag.server.domain.RecognitionLog;
import com.meditag.server.dto.RecognitionRequest;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.RecognitionLogRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class RecognitionService {

    /** 识别通道取值，与契约 §1.4 / §3.9 一致。 */
    static final Set<String> MODES = Set.of("nfc", "vision", "fallback");
    static final int DEFAULT_SIZE = 20;
    static final int MAX_SIZE = 200;

    private final RecognitionLogRepository repository;

    public RecognitionLog save(RecognitionRequest req) {
        return repository.save(RecognitionLog.builder()
                .id(req.id())
                .medicineId(req.medicineId())
                .packId(req.packId())
                .nfcUid(req.nfcUid())
                .recognitionMode(req.recognitionMode() != null ? req.recognitionMode() : "nfc")
                .confidence(req.confidence())
                .resultStatus(req.resultStatus())
                .deviceId(req.deviceId())
                .timestamp(req.timestampEpoch() != null
                        ? Instant.ofEpochSecond(req.timestampEpoch())
                        : Instant.now())
                .build());
    }

    /**
     * 识别记录查询（契约 §3.9）：按设备 / 识别通道 / 时间范围筛选，倒序分页。
     * from / to 为 epoch 秒且都含边界；非法取值一律 400，不静默纠正。
     */
    public Page<RecognitionLog> query(String deviceId, String recognitionMode, Long from, Long to,
                                      Integer page, Integer size) {
        int pageNo = page == null ? 0 : page;
        int pageSize = size == null ? DEFAULT_SIZE : size;
        if (pageNo < 0) throw ApiException.validation("page 不能为负数");
        if (pageSize < 1 || pageSize > MAX_SIZE) {
            throw ApiException.validation("size 必须在 1–" + MAX_SIZE + " 之间");
        }
        String mode = normalizeMode(recognitionMode);
        if (from != null && to != null && from > to) {
            throw ApiException.validation("from 不能晚于 to");
        }

        Specification<RecognitionLog> spec = (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (deviceId != null && !deviceId.isBlank()) {
                predicates.add(cb.equal(root.get("deviceId"), deviceId));
            }
            if (mode != null) {
                predicates.add(cb.equal(root.get("recognitionMode"), mode));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("timestamp"),
                        Instant.ofEpochSecond(from)));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("timestamp"),
                        Instant.ofEpochSecond(to)));
            }
            return predicates.isEmpty() ? cb.conjunction() : cb.and(predicates.toArray(new Predicate[0]));
        };

        Sort sort = Sort.by(Sort.Order.desc("timestamp"), Sort.Order.desc("id"));
        return repository.findAll(spec, PageRequest.of(pageNo, pageSize, sort));
    }

    private static String normalizeMode(String recognitionMode) {
        if (recognitionMode == null || recognitionMode.isBlank()) return null;
        String mode = recognitionMode.trim().toLowerCase(Locale.ROOT);
        if (!MODES.contains(mode)) {
            throw ApiException.validation("recognitionMode 仅支持 nfc|vision|fallback");
        }
        return mode;
    }
}
