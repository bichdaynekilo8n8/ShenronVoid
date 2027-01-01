package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;

final class GuardianVfxMaterial extends RenderType {
    static final RenderType LIGHT = create("shenron_guardian_light", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 4096, false, false,
            CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                    .setDepthTestState(LEQUAL_DEPTH_TEST).setCullState(NO_CULL)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY).setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false));

    private GuardianVfxMaterial() {
        super("shenron_guardian", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 4096,
                false, false, () -> {}, () -> {});
    }
}
