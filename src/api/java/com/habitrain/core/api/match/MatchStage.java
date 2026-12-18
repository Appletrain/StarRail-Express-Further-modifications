package com.habitrain.core.api.match;

/** Server reservation stage, including voting and loading before the native game starts. */
public enum MatchStage {
    LOBBY, VOTING, LOADING, STARTING, RUNNING, SETTLING, CLEANUP, UNKNOWN
}
