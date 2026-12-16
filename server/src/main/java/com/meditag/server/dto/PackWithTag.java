package com.meditag.server.dto;

import com.meditag.server.domain.MedicinePack;
import com.meditag.server.domain.NfcTag;

/** 一块实物板 + 其物理标签（未写标签时 tag 为 null）。 */
public record PackWithTag(MedicinePack pack, NfcTag tag) {}
