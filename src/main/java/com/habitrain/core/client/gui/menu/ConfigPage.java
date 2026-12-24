package com.habitrain.core.client.gui.menu;

import net.minecraft.client.gui.GuiGraphics;

/**
 * 配置中心子页接口。x,y,w,h 为内容区（不含顶部 Tab / 子 Tab / 底部保存栏）。
 *
 * <p><strong>手动文本框维护警告：</strong>子页自行 render 的 EditBox 不属于 Screen
 * 的子控件，根页面不会自动把输入交给它。必须同时转发 mouseClicked、keyPressed 和
 * charTyped；曾经的“停电通用冷却输入框无法输入”就是遗漏字符输入链路造成的。
 * 多文本框页面应使用 {@code EditBoxInputRouter}，不要分别维护三份字段清单。
 */
public interface ConfigPage {
    /** Optional custom save-bar contract for tabs that persist outside {@code habitrain_core.json}. */
    record SaveBarOverride(boolean enabled, boolean valid, String buttonLabel, String hint,
                           boolean errorHint, Runnable onSave) {}

    /** 是否有可修改选项（“其他”空态页返回 false → 不显示保存栏）。 */
    boolean canSave();
    /** 当前草稿是否允许提交；默认不增加额外校验。 */
    default boolean isSaveAllowed() { return canSave(); }
    /** 若当前页面自行接管底部保存栏（如服务器地图文件编辑），返回覆盖配置；否则返回 null。 */
    default SaveBarOverride saveBarOverride() { return null; }
    /** 是否在按 ESC 关闭中控台时跳过自动保存（高影响服务器文件编辑应显式点击保存）。 */
    default boolean skipAutoSaveOnClose() { return false; }
    /** 提交页面级待处理状态到配置模型（即时持久化；多数页面 no-op）。 */
    void save();
    /** 把聚焦/可编辑文本框写入配置模型（保存/切页/关闭前调用）。 */
    void flushPending();

    void render(GuiGraphics g, int mx, int my, float delta, int x, int y, int w, int h);
    /** 解除内容区剪裁后渲染下拉浮层与悬浮提示。 */
    default void renderOverlay(GuiGraphics g, int mx, int my, float delta) {}
    /** 当前是否有展开的顶层浮层需要优先拦截点击。 */
    default boolean hasActiveOverlay() { return false; }
    boolean mouseClicked(double mx, double my, int btn, int x, int y, int w, int h);
    boolean mouseDragged(double mx, double my, int btn, double dx, double dy, int x, int y, int w, int h);
    boolean mouseReleased(double mx, double my, int btn);
    boolean mouseScrolled(double mx, double my, double sx, double sy, int x, int y, int w, int h);
    boolean keyPressed(int key, int scan, int mod);
    boolean charTyped(char ch, int mod);
}
