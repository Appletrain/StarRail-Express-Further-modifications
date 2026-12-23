package com.habitrain.core.sync;

import java.net.InetSocketAddress;
import java.net.URI;
import java.util.*;

/** Only Options is exposed to the OP panel. Endpoints are local deployment settings. */
public record SyncSettings(String node, String relay, String peer, String listen, Options options) {
    public SyncSettings {
        node = Objects.requireNonNullElse(node, "").trim();
        relay = Objects.requireNonNullElse(relay, "").trim();
        peer = Objects.requireNonNullElse(peer, "").trim();
        listen = Objects.requireNonNullElse(listen, "").trim();
        Objects.requireNonNull(options);
    }
    public enum Mode { OFF, AUTO, RELAY, PEER }
    public record Options(Mode mode, int seconds, boolean vanilla, boolean sre, boolean lottery, boolean matches, boolean extras) {
        public Options {
            Objects.requireNonNull(mode);
            if (seconds < 5 || seconds > 3600) throw new IllegalArgumentException("Invalid interval");
        }
        boolean enabled(String group) {
            return mode != Mode.OFF && switch (group) {
                case "stats", "advancements" -> vanilla;
                case "sre" -> sre;
                case "lottery" -> lottery;
                case "matches" -> matches;
                default -> extras;
            };
        }
    }
    static SyncSettings defaults() {
        return new SyncSettings("", "", "", "", new Options(Mode.OFF, 30, true, true, true, true, true));
    }
    SyncSettings with(Options updated) { return new SyncSettings(node, relay, peer, listen, updated); }
    boolean relayEnabled() { return !relay.isBlank() && (options.mode == Mode.AUTO || options.mode == Mode.RELAY); }
    boolean peerEnabled() { return !peer.isBlank() && !listen.isBlank() && (options.mode == Mode.AUTO || options.mode == Mode.PEER); }
    boolean configured() {
        if (options.mode == Mode.OFF) return false;
        if (!node.matches("[A-Za-z0-9_-]{1,32}") || !(relayEnabled() || peerEnabled())) return false;
        if (relayEnabled()) endpoint(relay);
        if (peerEnabled()) { endpoint(peer); endpoint(listen); }
        return true;
    }
    static URI endpoint(String value) {
        URI uri = URI.create("tls://" + value);
        if (uri.getHost() == null || uri.getPort() < 1 || uri.getPort() > 65535 || !value.equals(uri.getRawAuthority())
                || uri.getUserInfo() != null) throw new IllegalArgumentException("Expected host:port");
        return uri;
    }
    static InetSocketAddress address(String value) {
        URI uri = endpoint(value);
        return new InetSocketAddress(uri.getHost(), uri.getPort());
    }
}
