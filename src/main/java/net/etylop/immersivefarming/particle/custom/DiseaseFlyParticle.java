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
 * Small fly circling a diseased crop around the position it was spawned at, bobbing and sometimes turning back.
 */
@OnlyIn(Dist.CLIENT)
public class DiseaseFlyParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final double cx, cy, cz;
    private final double radius;
    private double angle;
    private double speed;

    protected DiseaseFlyParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
        // Not the constructor taking a speed: it would add its own random velocity
        super(level, x, y, z);
        this.sprites = sprites;
        this.cx = x;
        this.cy = y;
        this.cz = z;
        this.radius = 0.25 + 0.2 * this.random.nextDouble();
        this.speed = (0.15 + 0.15 * this.random.nextDouble()) * (this.random.nextBoolean() ? 1 : -1);
        this.angle = this.random.nextDouble() * Mth.TWO_PI;
        this.lifetime = 60 + this.random.nextInt(40);
        this.quadSize = 0.07F;
        this.hasPhysics = false;
        this.xd = this.yd = this.zd = 0;
        // Start on the orbit rather than in its centre, so that the first tick doesn't jump
        this.setPos(cx + radius * Math.cos(angle), cy, cz + radius * Math.sin(angle));
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        this.setSprite(sprites.get(0, 1));
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        if (this.age++ >= this.lifetime) {
            this.remove();
            return;
        }
        if (this.random.nextInt(20) == 0) this.speed = -this.speed;
        this.angle += this.speed;
        this.setPos(cx + radius * Math.cos(angle), cy + 0.06 * Math.sin(this.age * 0.35), cz + radius * Math.sin(angle));
        // Wing flap: SpriteSet.get(age, lifetime) picks age * (count - 1) / lifetime, so frames 0 and 1 alternate
        this.setSprite(this.sprites.get(this.age % 2, 1));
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
            return new DiseaseFlyParticle(level, x, y, z, this.sprites);
        }
    }
}
