package com.meditag.server.dto;

/** 概览统计：批次数（total/expiring/expired）+ 实物板数。 */
public record StatsResponse(
        long total,
        long expiring,
        long expired,
        long packTotal,
        long packOpened,
        long packUsedUp
) {}
