package com.meditag.server.controller;

import com.meditag.server.auth.AuthContext;
import com.meditag.server.domain.Medicine;
import com.meditag.server.dto.*;
import com.meditag.server.service.MedicineService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/medicines")
@RequiredArgsConstructor
public class MedicineController {

    private final MedicineService service;

    /** 多板建档：1 Medicine + N Pack + N Tag 一次事务（幂等，以 medicine.id 为键）。 */
    @PostMapping
    public MedicineDetail createBatch(@Valid @RequestBody RegisterMedicineRequest req) {
        return service.createBatch(req, AuthContext.familyId(), AuthContext.isDevice());
    }

    @PutMapping("/{id}")
    public Medicine update(@PathVariable String id,
                           @Valid @RequestBody MedicineRequest req) {
        return service.updateMedicine(id, req, AuthContext.familyId());
    }

    /** 药品批次详情（含其所有板/标签）。 */
    @GetMapping("/{id}")
    public MedicineDetail get(@PathVariable String id) {
        return service.getDetail(id, AuthContext.familyId());
    }

    /** 库存列表：当前家庭按批次，附板数与过期状态。 */
    @GetMapping
    public List<MedicineSummary> list(@RequestParam(required = false) String status) {
        return service.listSummaries(AuthContext.familyId(), status);
    }
}
