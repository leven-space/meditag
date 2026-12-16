package com.meditag.server.repository;

import com.meditag.server.domain.NfcTag;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface NfcTagRepository extends JpaRepository<NfcTag, String> {

    List<NfcTag> findByPackId(String packId);
}
