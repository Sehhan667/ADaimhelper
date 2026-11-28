package dev.aimhelper.integration;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.aimhelper.config.AimConfigScreen;

/**
 * 这个类只在装了 ModMenu 时才会被加载（fabric.mod.json 里的 "modmenu" 入口点）。
 * 没装 ModMenu 的人完全不会碰到它，所以 modmenu 是软依赖。
 */
public class AimHelperModMenu implements ModMenuApi {

    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return AimConfigScreen::new;
    }
}
