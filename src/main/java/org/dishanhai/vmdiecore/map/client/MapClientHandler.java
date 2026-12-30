package org.dishanhai.vmdiecore.map.client;

import net.minecraft.client.Minecraft;
import org.dishanhai.vmdiecore.map.MapNetwork;

/** 客户端包处理入口，只在客户端加载。 */
public final class MapClientHandler {

    public static void openVisitPoint(MapNetwork.OpenVisitPoint payload) {
        Minecraft.getInstance().setScreen(new VisitPointScreen(payload));
    }

    public static void openConsole(MapNetwork.OpenConsole payload) {
        Minecraft.getInstance().setScreen(new MapConsoleScreen(payload));
    }

    private MapClientHandler() {
    }
}
