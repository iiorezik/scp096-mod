package com.scp096mod.client;

import com.scp096mod.Scp096Entity;
import com.scp096mod.Scp096Mod;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.MovingSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;

/** Звук идёт за SCP-096; чем ближе игрок, тем громче. */
public class Scp096Sound extends MovingSoundInstance {
    private static final int CRY = 0, SCREAM = 1, RUN = 2;

    public final int kind;
    private final Scp096Entity scp;

    static int kindFor(int state) {
        return switch (state) {
            case Scp096Entity.SIT -> CRY;
            case Scp096Entity.RISE, Scp096Entity.SCREAM -> SCREAM;
            case Scp096Entity.CHASE -> RUN;
            default -> -1;
        };
    }

    private static SoundEvent event(int kind) {
        return kind == CRY ? Scp096Mod.CRY : kind == SCREAM ? Scp096Mod.SCREAM : Scp096Mod.RUN;
    }

    Scp096Sound(Scp096Entity scp, int kind) {
        super(event(kind), SoundCategory.HOSTILE, SoundInstance.createRandom());
        this.scp = scp;
        this.kind = kind;
        this.repeat = kind != SCREAM;
        this.repeatDelay = 0;
        this.attenuationType = SoundInstance.AttenuationType.NONE; // громкость считаем сами
        update();
    }

    private void update() {
        this.x = scp.getX();
        this.y = scp.getY() + 1.5;
        this.z = scp.getZ();
        var player = MinecraftClient.getInstance().player;
        if (player == null) return;
        float range = kind == CRY ? 32f : 80f;
        float near = Math.max(0f, 1f - player.distanceTo(scp) / range);
        this.volume = Math.max(0.02f, near * near);
    }

    @Override
    public void tick() {
        if (scp.isRemoved()) {
            setDone();
            return;
        }
        update();
    }

    void stop() {
        setDone();
    }
}
