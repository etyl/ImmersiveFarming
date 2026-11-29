package net.etylop.immersivefarming.particle;

import net.etylop.immersivefarming.ImmersiveFarming;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class IFParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLE_TYPES =
            DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, ImmersiveFarming.MOD_ID);

    public static final RegistryObject<SimpleParticleType> SPRINKLER_PARTICLES =
            PARTICLE_TYPES.register("sprinkler_particles", () -> new SimpleParticleType(true));

    // Mould spore rising from diseased crops. Not "always shown": it follows the particle setting and distance limit
    public static final RegistryObject<SimpleParticleType> CONTAMINATION_PARTICLES =
            PARTICLE_TYPES.register("contamination_particles", () -> new SimpleParticleType(false));
    // Fly circling diseased crops
    public static final RegistryObject<SimpleParticleType> DISEASE_FLY =
            PARTICLE_TYPES.register("disease_fly", () -> new SimpleParticleType(false));

    public static void register(IEventBus eventBus) {
        PARTICLE_TYPES.register(eventBus);
    }
}
