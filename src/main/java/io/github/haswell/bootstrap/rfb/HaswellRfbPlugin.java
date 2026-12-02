package io.github.haswell.bootstrap.rfb;

import com.gtnewhorizons.retrofuturabootstrap.api.PluginContext;
import com.gtnewhorizons.retrofuturabootstrap.api.RfbClassTransformer;
import com.gtnewhorizons.retrofuturabootstrap.api.RfbPlugin;
import io.github.haswell.bootstrap.DeferredLibraries;
import io.github.haswell.bootstrap.Lwjgl3ifyIntegration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class HaswellRfbPlugin implements RfbPlugin {
    @Override
    public void onConstruction(@NotNull PluginContext ctx) {
        Lwjgl3ifyIntegration.registerExtensibleEnums();
        DeferredLibraries.attachSupported();
    }

    @Override
    public @Nullable RfbClassTransformer @Nullable [] makeTransformers() {
        return new RfbClassTransformer[]{new JoptSimpleCompatTransformer()};
    }
}
