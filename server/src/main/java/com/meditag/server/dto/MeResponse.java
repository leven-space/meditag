package com.meditag.server.dto;

import java.util.List;

/** 当前用户 + 所属家庭 + 当前家庭。 */
public record MeResponse(UserView user, String currentFamilyId, List<FamilyView> families) {}
