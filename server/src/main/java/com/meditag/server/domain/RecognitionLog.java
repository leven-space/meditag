package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/** 识别记录。resultStatus: valid|expiring|expired|unknown */
@Entity
@Table(name = "recognition_log")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecognitionLog {

    @Id
    private String id;
    private String medicineId;
    /** 碰的是哪块板（v3.5 新增）。 */
    private String packId;
    private String nfcUid;
    /** 识别通道：nfc / vision / fallback（v3.5 预留）。 */
    private String recognitionMode;
    /** 视觉候选置信度；nfc 模式为空。 */
    private Double confidence;
    private String resultStatus;
    private String deviceId;
    private Instant timestamp;
}
