package com.habitrain.core.api.match;

import java.util.UUID;

/** Stable from reservation through settlement. Neither a save key nor a role configuration version. */
public record MatchRoundId(UUID serverId, long roundId, String dimension) {}
