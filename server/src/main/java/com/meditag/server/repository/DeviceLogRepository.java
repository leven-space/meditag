package com.meditag.server.repository;

import com.meditag.server.domain.DeviceLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface DeviceLogRepository extends JpaRepository<DeviceLog, String> {

    /**
     * 家庭内日志查询：deviceId/level 为可选条件。
     * 用 JPQL 显式处理 null，避免派生查询生成 `= null` 永远查不到数据。
     */
    @Query("select l from DeviceLog l where l.familyId = :familyId"
            + " and (:deviceId is null or l.deviceId = :deviceId)"
            + " and (:level is null or l.level = :level)"
            + " and l.timestamp between :from and :to"
            + " order by l.timestamp desc")
    List<DeviceLog> search(@Param("familyId") String familyId,
                           @Param("deviceId") String deviceId,
                           @Param("level") String level,
                           @Param("from") Instant from,
                           @Param("to") Instant to);
}
