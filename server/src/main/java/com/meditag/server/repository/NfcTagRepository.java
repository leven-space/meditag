package com.meditag.server.repository;

import com.meditag.server.domain.NfcTag;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface NfcTagRepository extends JpaRepository<NfcTag, String> {

    Optional<NfcTag> findFirstByPackId(String packId);

    List<NfcTag> findByPackIdIn(List<String> packIds);

    void deleteByPackIdIn(List<String> packIds);
}
