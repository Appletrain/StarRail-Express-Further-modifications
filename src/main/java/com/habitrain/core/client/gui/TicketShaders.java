package com.habitrain.core.client.gui;

import com.habitrain.core.HabiTrainCore;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;

/**
 * 结算车票与乘务机密卷宗核心着色器注册表：
 * <ul>
 *   <li>{@code ticket_paper} / {@code ticket_ghost}：结算车票纸面弯折、燃烧与人像浮现；</li>
 *   <li>{@code archive_material}：胡桃木书桌、摩洛哥细纹皮革、锯齿防伪车票与叠层棉浆卷宗纸（实时台灯空间光照）；</li>
 *   <li>{@code archive_lamp}：程序化 3D 旋压/铸造东方黄铜材质着色器（台灯、五阶梯大夹扣、包角、搭扣与黄铜书签共用）；</li>
 *   <li>{@code archive_item}：程序化 3D 浮雕道具与可动机械部件（怀表指针、玻璃药剂、烤蓝钢枪械、黄铜钥匙）PBR 着色器。</li>
 * </ul>
 */
public final class TicketShaders {
    private static ShaderInstance paper;
    private static ShaderInstance ghost;
    private static ShaderInstance portrait;
    private static ShaderInstance archiveMaterial;
    private static ShaderInstance archiveLamp;
    private static ShaderInstance archiveItem;

    private TicketShaders() {
    }

    public static void register() {
        CoreShaderRegistrationCallback.EVENT.register(context -> {
            // GameRenderer commits these consumers only after every shader has compiled.
            // Propagate compile failure so Minecraft rolls back the reload; swallowing it
            // would let the old shader be closed while this class still retained it.
            context.register(id("ticket_paper"), DefaultVertexFormat.POSITION_TEX_COLOR, program -> paper = program);
            context.register(id("archive_material"), DefaultVertexFormat.POSITION_TEX_COLOR, program -> archiveMaterial = program);
            context.register(id("archive_lamp"), DefaultVertexFormat.BLOCK, program -> archiveLamp = program);
            context.register(id("archive_item"), DefaultVertexFormat.BLOCK, program -> archiveItem = program);
            context.register(id("ticket_ghost"), DefaultVertexFormat.POSITION_TEX_COLOR, program -> ghost = program);
            context.register(id("ticket_portrait"), DefaultVertexFormat.POSITION_TEX, program -> portrait = program);
        });
    }

    static ShaderInstance portrait() {
        return portrait;
    }

    static ShaderInstance archiveMaterial() {
        return archiveMaterial;
    }

    static ShaderInstance archiveLamp() {
        return archiveLamp;
    }

    static ShaderInstance archiveItem() {
        return archiveItem;
    }

    static ShaderInstance paper() {
        return paper;
    }

    static ShaderInstance ghost() {
        return ghost;
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(HabiTrainCore.MOD_ID, path);
    }
}

