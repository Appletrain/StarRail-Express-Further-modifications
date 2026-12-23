package com.habitrain.core.sync;

import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;

/** Standalone Java 21 entrypoint. No Minecraft, Fabric or third-party classpath. */
public final class SyncRelay {
    public static void main(String[] args) throws Exception {
        var tls = new SyncTransport(Path.of(args[0]), System.getenv("HABI_SYNC_PASSWORD"));
        var store = new SyncReplica(Path.of(args[1]));
        try (var listener = tls.new Listener(new InetSocketAddress(Integer.parseInt(args[2])), store, true, key -> true)) {
            System.out.println("HabiTrain sync relay listening on TCP " + listener.port());
            new CountDownLatch(1).await();
        }
    }
}
