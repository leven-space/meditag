package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/** 识别记录。result_status: valid|expiring|expired|unknown */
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
    private String nfcUid;
    private String resultStatus;
    private String deviceId;
    private Instant timestamp;
}
