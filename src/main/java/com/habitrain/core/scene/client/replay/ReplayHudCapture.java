package com.habitrain.core.scene.client.replay;

import io.wifi.starrailexpress.contract.client.HudFrameObserver;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

public final class ReplayHudCapture implements HudFrameObserver {
    @Override public void begin(GuiGraphics graphics) { ReplayVisualClient.begin(graphics); }
    @Override public void end() { ReplayVisualClient.end(); }
    @Override public void text(GuiGraphics graphics, Component text, float x, float y, int color, boolean shadow) {
        if (ReplayVisualClient.collecting()) ReplayVisualClient.draw(graphics, shadow ? 1 : 0, x,y,x,y,color,text.getString(),null);
    }
    @Override public void sequence(GuiGraphics graphics, FormattedCharSequence text, float x, float y, int color, boolean shadow) {
        if (!ReplayVisualClient.collecting()) return;
        var value = new StringBuilder(); text.accept((index,style,code) -> { value.appendCodePoint(code); return value.length() < 512; });
        ReplayVisualClient.draw(graphics, shadow ? 1 : 0, x,y,x,y,color,value.toString(),null);
    }
    @Override public void fill(GuiGraphics graphics,int x,int y,int xx,int yy,int z,int color) {
        ReplayVisualClient.draw(graphics,2,x,y,xx,yy,color,"",null);
    }
    @Override public void texture(GuiGraphics graphics, ResourceLocation texture,int x,int xx,int y,int yy,int z,float u,float uu,float v,float vv,float red,float green,float blue,float alpha) {
        if (ReplayVisualClient.collecting()) ReplayVisualClient.draw(graphics,3,x,y,xx,yy,net.minecraft.util.FastColor.ARGB32.color((int)(255*alpha),(int)(255*red),(int)(255*green),(int)(255*blue)),texture.toString(),new float[]{u,uu,v,vv});
    }
    @Override public void sprite(GuiGraphics graphics,ResourceLocation sprite,int x,int y,int width,int height) {
        if (ReplayVisualClient.collecting()) ReplayVisualClient.draw(graphics,4,x,y,x+width,y+height,-1,sprite.toString(),null);
    }
}
