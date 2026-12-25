package com.scp096mod.client;

import com.scp096mod.Scp096Mod;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;

/** Круглая модель из Blender: сетка + кости, позы считаются на лету. */
public final class Scp096Model {
    private static Scp096Model instance;

    private final float[][] rest;
    private final int[][] boneIds;
    private final float[][] weights;
    private final int[] indices;      // по 4 на грань
    private final float[][] corners;  // u, v, nx, ny, nz
    private final float[][][] clips;  // [анимация][кадр][кость * 12]
    private final float[] pos;
    private final float[] matrix;

    public static Scp096Model get() {
        if (instance == null) instance = new Scp096Model();
        return instance;
    }

    private Scp096Model() {
        try (InputStream raw = Scp096Model.class.getResourceAsStream("/assets/" + Scp096Mod.ID + "/model/scp096.bin");
             DataInputStream in = new DataInputStream(new BufferedInputStream(raw))) {
            int vertices = in.readInt();
            int bones = in.readInt();
            rest = new float[vertices][3];
            boneIds = new int[vertices][4];
            weights = new float[vertices][4];
            for (int i = 0; i < vertices; i++) {
                for (int k = 0; k < 3; k++) rest[i][k] = in.readFloat();
                for (int k = 0; k < 4; k++) {
                    boneIds[i][k] = in.readUnsignedByte();
                    weights[i][k] = in.readFloat();
                }
            }
            int quads = in.readInt();
            indices = new int[quads * 4];
            corners = new float[quads * 4][5];
            for (int i = 0; i < quads * 4; i++) {
                indices[i] = in.readUnsignedShort();
                for (int k = 0; k < 5; k++) corners[i][k] = in.readFloat();
            }
            clips = new float[in.readInt()][][];
            for (int c = 0; c < clips.length; c++) {
                clips[c] = new float[in.readInt()][bones * 12];
                for (float[] frame : clips[c]) {
                    for (int k = 0; k < frame.length; k++) frame[k] = in.readFloat();
                }
            }
            pos = new float[vertices * 3];
            matrix = new float[bones * 12];
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось загрузить модель SCP-096", e);
        }
    }

    public void render(int clip, float time, boolean loop, MatrixStack.Entry entry, VertexConsumer buffer, int light) {
        float[][] frames = clips[clip];
        int n = frames.length;
        time = loop ? time % n : Math.min(time, n - 1);
        int a = (int) time;
        int b = loop ? (a + 1) % n : Math.min(a + 1, n - 1);
        float f = time - a;
        for (int k = 0; k < matrix.length; k++) matrix[k] = frames[a][k] + (frames[b][k] - frames[a][k]) * f;

        for (int i = 0; i < rest.length; i++) {
            float x = rest[i][0], y = rest[i][1], z = rest[i][2];
            float px = 0, py = 0, pz = 0;
            for (int j = 0; j < 4; j++) {
                float w = weights[i][j];
                if (w == 0) continue;
                int m = boneIds[i][j] * 12;
                px += w * (matrix[m] * x + matrix[m + 1] * y + matrix[m + 2] * z + matrix[m + 3]);
                py += w * (matrix[m + 4] * x + matrix[m + 5] * y + matrix[m + 6] * z + matrix[m + 7]);
                pz += w * (matrix[m + 8] * x + matrix[m + 9] * y + matrix[m + 10] * z + matrix[m + 11]);
            }
            pos[i * 3] = px;
            pos[i * 3 + 1] = py;
            pos[i * 3 + 2] = pz;
        }

        for (int i = 0; i < indices.length; i++) {
            int v = indices[i];
            float[] c = corners[i];
            // нормаль поворачиваем главной костью вершины
            int m = boneIds[v][0] * 12;
            float nx = matrix[m] * c[2] + matrix[m + 1] * c[3] + matrix[m + 2] * c[4];
            float ny = matrix[m + 4] * c[2] + matrix[m + 5] * c[3] + matrix[m + 6] * c[4];
            float nz = matrix[m + 8] * c[2] + matrix[m + 9] * c[3] + matrix[m + 10] * c[4];
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-6f) len = 1;
            buffer.vertex(entry, pos[v * 3], pos[v * 3 + 1], pos[v * 3 + 2])
                    .color(255, 255, 255, 255)
                    .texture(c[0], c[1])
                    .overlay(OverlayTexture.DEFAULT_UV)
                    .light(light)
                    .normal(entry, nx / len, ny / len, nz / len);
        }
    }
}
