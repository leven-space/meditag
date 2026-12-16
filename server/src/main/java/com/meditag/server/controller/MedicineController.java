package com.meditag.server.controller;

import com.meditag.server.domain.Medicine;
import com.meditag.server.dto.MedicineRequest;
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

    /** 上报/新建（幂等，以 id 为键）。 */
    @PostMapping
    public ResponseEntity<Medicine> upsert(@Valid @RequestBody MedicineRequest req) {
        return ResponseEntity.ok(service.upsert(req));
    }

    @PutMapping("/{id}")
    public ResponseEntity<Medicine> update(@PathVariable String id,
                                           @Valid @RequestBody MedicineRequest req) {
        if (!id.equals(req.id())) return ResponseEntity.badRequest().build();
        return ResponseEntity.ok(service.upsert(req));
    }

    /** 识别时查详情。 */
    @GetMapping("/{id}")
    public ResponseEntity<Medicine> get(@PathVariable String id) {
        Medicine m = service.findById(id);
        return m == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(m);
    }

    @GetMapping
    public List<Medicine> list(@RequestParam(required = false) String familyId,
                               @RequestParam(required = false) String status) {
        // status 过滤（临期/过期）由前端按 expiryDate 计算；此处先按 family 过滤。
        return service.listByFamily(familyId);
    }
}
