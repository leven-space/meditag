package com.meditag.server.controller;

import com.meditag.server.dto.InventoryItem;
import com.meditag.server.dto.MedicineDetailResponse;
import com.meditag.server.dto.MedicineRequest;
import com.meditag.server.exception.ApiException;
import com.meditag.server.service.MedicineService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1/medicines")
@RequiredArgsConstructor
public class MedicineController {

    private final MedicineService service;

    /** 上报/新建药品批次：1 批次 + N 板 + N 标签，一次事务（幂等，以 id 为键）。 */
    @PostMapping
    public ResponseEntity<MedicineDetailResponse> upsert(@Valid @RequestBody MedicineRequest req) {
        return ResponseEntity.ok(service.upsert(req));
    }

    @PutMapping("/{id}")
    public ResponseEntity<MedicineDetailResponse> update(@PathVariable String id,
                                                         @Valid @RequestBody MedicineRequest req) {
        if (!id.equals(req.id())) throw ApiException.validation("路径 id 与请求体 id 不一致");
        return ResponseEntity.ok(service.upsert(req));
    }

    /** 批次详情（含其所有板与标签）。 */
    @GetMapping("/{id}")
    public MedicineDetailResponse get(@PathVariable String id) {
        return service.detail(id);
    }

    /** 库存查询：按批次返回状态与板数，status 由服务端口径计算后过滤。 */
    @GetMapping
    public List<InventoryItem> list(@RequestParam(required = false) String familyId,
                                    @RequestParam(required = false) String status) {
        return service.listInventory(familyId, status);
    }
}
