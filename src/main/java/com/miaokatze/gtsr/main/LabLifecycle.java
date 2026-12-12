// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.main;

import java.util.Iterator;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;

import cpw.mods.fml.common.event.FMLServerStartingEvent;

/** The replacement archive owns the provider and its descriptor. Never discover it on a normal boot. */
public interface LabLifecycle {

    static LabLifecycle preInit(boolean enabled) {
        if (!enabled) return null;
        LabLifecycle provider;
        try {
            Iterator<LabLifecycle> providers = ServiceLoader
                .load(LabLifecycle.class, LabLifecycle.class.getClassLoader())
                .iterator();
            if (!providers.hasNext())
                throw new IllegalStateException("Install the matching GTSR and Core -testlab jars");
            provider = providers.next();
            if (providers.hasNext()) throw new IllegalStateException("Multiple GTSR -testlab providers");
        } catch (ServiceConfigurationError failure) {
            throw new IllegalStateException("Cannot load the GTSR -testlab provider", failure);
        }
        provider.register();
        return provider;
    }

    void register();

    void serverStarting(FMLServerStartingEvent event);
}
