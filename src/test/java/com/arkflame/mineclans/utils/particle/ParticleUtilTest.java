package com.arkflame.mineclans.utils.particle;

import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class ParticleUtilTest {

    @Test
    public void nonParticleValuesAreNeverParticles() {
        // Effects on 1.8 and any unresolved marker must not reach a Particle cast
        assertFalse(ParticleUtil.isParticle(null));
        assertFalse(ParticleUtil.isParticle("SMOKE"));
        assertFalse(ParticleUtil.isParticle(new Object()));
    }
}
