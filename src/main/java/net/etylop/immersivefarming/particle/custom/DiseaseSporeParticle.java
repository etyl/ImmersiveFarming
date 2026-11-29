package net.etylop.immersivefarming.particle.custom;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Mould spore rising slowly from a diseased crop, swaying as it goes, then dissipating.
 * Also used as the puff when a disease spreads, and when a sick crop is cured.
 */
@OnlyIn(Dist.CLIENT)
public class DiseaseSporeParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final float phase;

    protected DiseaseSporeParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, SpriteSet sprites) {
        // Not the constructor taking a speed: it would add its own random velocity, and the spores would shoot off
        super(level, x, y, z);
        this.sprites = sprites;
        this.xd = vx + (this.random.nextDouble() - 0.5) * 0.01;
        this.yd = vy;
        this.zd = vz + (this.random.nextDouble() - 0.5) * 0.01;
        this.lifetime = 40 + this.random.nextInt(30);
        this.quadSize *= 0.4F + 0.35F * this.random.nextFloat();
        this.friction = 0.96F;
        this.gravity = -0.004F;   // floats up
        this.hasPhysics = false;
        this.alpha = 0;
        this.phase = this.random.nextFloat() * Mth.TWO_PI;
        // From violet to a lavender white: plain white or grey spores read as smoke against the sky
        float t = this.random.nextFloat();
        this.setColor(Mth.lerp(t, 0.58F, 0.84F), Mth.lerp(t, 0.40F, 0.76F), Mth.lerp(t, 0.68F, 0.88F));
        this.setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        this.xd += 0.0006 * Mth.sin(this.age * 0.15F + this.phase);
        this.zd += 0.0006 * Mth.cos(this.age * 0.15F + this.phase);
        this.setSpriteFromAge(this.sprites);
        // Fades in, then out at the end of its life
        this.alpha = Math.min(1, this.age / 6F) * Math.min(1, (this.lifetime - this.age) / 15F) * 0.85F;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @OnlyIn(Dist.CLIENT)
    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double dx, double dy, double dz) {
            return new DiseaseSporeParticle(level, x, y, z, dx, dy, dz, this.sprites);
        }
    }
}
