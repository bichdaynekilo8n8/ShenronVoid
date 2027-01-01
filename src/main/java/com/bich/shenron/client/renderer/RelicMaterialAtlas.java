package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

record RelicMaterialAtlas(int frames, int width, int height, int border, int frameTicks) {
    RelicMaterialAtlas {
        if (frames < 1 || frames > 32 || width < 4 || height < 4 || border < 0
                || border*2 >= Math.min(width,height) || frameTicks < 1)
            throw new IllegalArgumentException("Invalid Relic material atlas");
    }

    int frame(double age) { return Math.floorMod((int)Math.floor(age/frameTicks),frames); }
    float u(float local,int frame) {
        float inset=border+.5f;
        return (frame*width+inset+Math.clamp(local,0f,1f)*(width-2*inset))/(frames*width);
    }

    float v(float local) {
        float inset=border+.5f;
        return (inset+Math.clamp(local,0f,1f)*(height-2*inset))/height;
    }

    static Map<String, RelicMaterialAtlas> read(ResourceManager resources) {
        var path=ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID,"textures/vfx/relic/atlases.json");
        try (var reader=resources.openAsReader(path)) {
            var result=new HashMap<String,RelicMaterialAtlas>();
            for (var group : JsonParser.parseReader(reader).getAsJsonArray()) {
                var data=group.getAsJsonObject();
                var atlas=new RelicMaterialAtlas(data.get("frames").getAsInt(),data.get("width").getAsInt(),
                        data.get("height").getAsInt(),data.get("border").getAsInt(),data.get("frameTicks").getAsInt());
                for (var texture:data.getAsJsonArray("textures"))
                    result.put("textures/vfx/relic/"+texture.getAsString()+".png",atlas);
            }
            return Map.copyOf(result);
        } catch (IOException | RuntimeException error) {
            ShenronMod.LOGGER.warn("Could not read Relic material atlases {}",path,error);
            return Map.of();
        }
    }
}
