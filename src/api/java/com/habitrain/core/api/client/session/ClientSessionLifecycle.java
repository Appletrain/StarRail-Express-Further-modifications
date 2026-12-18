package com.habitrain.core.api.client.session;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 面向全生态开放的双端同 JVM（IntegratedServer + Render Thread）安全客户端会话生命周期总线。
 *
 * <p>核心解决痛点：
 * <ol>
 *   <li>单机/局域网房主模式下，Render 线程与 IntegratedServer 共享全部 static 字段；通过 {@code integratedServerActive}
 *       显式警示下游严禁清理双端共享注册表或服务端权威状态。</li>
 *   <li>提供单调递增的 {@code connectionGenerationId}，任何 S2C 异步 {@code minecraft.execute(...)} 回调落盘前调用
 *       {@link #isGenerationValid(long)} 即可 100% 拦截上一局或上一个服务器的在途延迟包。</li>
 *   <li>每个下游清理器均由独立 {@code try / catch} 包裹，防止单个附属模组空指针导致后续模组静态缓存泄漏。</li>
 * </ol>
 */
public final class ClientSessionLifecycle {

    private static final Logger LOGGER = LoggerFactory.getLogger("HabiTrain/ClientSessionLifecycle");
    private static final AtomicLong GENERATION_COUNTER = new AtomicLong(1L);
    private static final List<RegisteredParticipant> PARTICIPANTS = new CopyOnWriteArrayList<>();

    private ClientSessionLifecycle() {}

    public enum ResetTrigger {
        CONNECTION_INIT,
        ROUND_ENDED,
        DISCONNECT,
        REPLAY_ENTER,
        REPLAY_EXIT
    }

    public record SessionResetContext(
            ResetTrigger trigger,
            boolean integratedServerActive,
            long connectionGenerationId
    ) {}

    @FunctionalInterface
    public interface ResetParticipant {
        void onClientSessionReset(SessionResetContext ctx);
    }

    private record RegisteredParticipant(String ownerModId, ResetParticipant participant) {}

    public static void registerParticipant(String ownerModId, ResetParticipant participant) {
        Objects.requireNonNull(ownerModId, "ownerModId");
        Objects.requireNonNull(participant, "participant");
        PARTICIPANTS.add(new RegisteredParticipant(ownerModId, participant));
    }

    /** 获取当前客户端连接代次号（接收 S2C 网络包准备切回主线程前捕获） */
    public static long currentGenerationId() {
        return GENERATION_COUNTER.get();
    }

    /** 渲染线程异步任务执行前核验连接代次是否仍然有效 */
    public static boolean isGenerationValid(long capturedGenerationId) {
        return capturedGenerationId == GENERATION_COUNTER.get();
    }

    /** 由 L2 核心网络/回放状态机在渲染主线程统一派发 */
    public static void dispatchReset(ResetTrigger trigger, boolean integratedServerActive) {
        long genId = (trigger == ResetTrigger.CONNECTION_INIT || trigger == ResetTrigger.DISCONNECT)
                ? GENERATION_COUNTER.incrementAndGet()
                : GENERATION_COUNTER.get();

        SessionResetContext ctx = new SessionResetContext(trigger, integratedServerActive, genId);
        for (RegisteredParticipant entry : PARTICIPANTS) {
            try {
                entry.participant().onClientSessionReset(ctx);
            } catch (Throwable t) {
                LOGGER.error(
                        "[ClientSessionLifecycle] Participant '{}' threw exception during {} (integrated={})",
                        entry.ownerModId(),
                        trigger,
                        integratedServerActive,
                        t
                );
            }
        }
    }
}
