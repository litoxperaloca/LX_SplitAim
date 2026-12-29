package lx.splitaim;

import java.util.ArrayList;

import zombie.CombatManager;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoCamera;
import zombie.iso.IsoCell;
import zombie.iso.IsoUtils;
import zombie.iso.PlayerCamera;
import zombie.iso.Vector2;
import zombie.iso.Vector3;
import zombie.input.AimingMode;

/**
 * Logica del aim assist (llamada desde los advices de Patch_LerpAiming).
 *
 * Diferencias clave con el mod original:
 *  1. Estado POR JUGADOR (AimState.*[p]).
 *  2. Proyeccion RELATIVA AL VIEWPORT: el reticulo de mando (AimingReticle.aimingPositions)
 *     vive en pixeles relativos al viewport del jugador. El original usaba
 *     LuaManager.GlobalObject.isoToScreenX/Y, que SUMA IsoCamera.getScreenLeft/Top(player):
 *     para el jugador 1 es 0 (funciona), para el jugador 2 desplaza todas las zonas
 *     media pantalla -> nunca "engancha". Ese era el bug de split-screen.
 *  3. Lock-on estilo B41: el stick elige al zombie mas alineado con su direccion y el
 *     reticulo se posa sobre su torso proyectado en 3D, asi el rayo balistico de B42
 *     resuelve solo la altura (zombies en el piso, arrastrandose o en otro nivel).
 *
 * Todo corre en el hilo principal (AimingReticle.update), sin concurrencia.
 * Cualquier excepcion se captura: un fallo del mod nunca debe tumbar el frame del juego.
 */
public final class AimLogic {
    private AimLogic() {}

    /** Salida de onEnter: nuevo target del reticulo (solo valido si onEnter devolvio true). */
    public static float outTargetX;
    public static float outTargetY;

    private static final Vector3 bone1 = new Vector3();
    private static final Vector3 bone2 = new Vector3();
    private static int errors = 0;
    private static boolean disabledByErrors = false;

    // La lista de zombies se recorre entera con cuentas baratas; huesos y linea de vision, que son lo
    // caro, solo para los mas cercanos dentro del cono. Antes se miraban los primeros 400 de la lista,
    // que no esta ordenada: en una horda podia quedar afuera el que tenias encima.
    private static final Nearest<IsoZombie> near = new Nearest<>(128);

    // ------------------------------------------------------------------ onEnter
    public static boolean onEnter(AimingMode mode, IsoPlayer player, Vector2 src, float targetX, float targetY,
                                  float centerX, float centerY) {
        if (disabledByErrors || player == null) return false;
        int p = AimState.idx(player.getIndex());
        if (p < 0) return false;
        AimState.beginFrame(p);
        AimState.stickScreenX[p] = targetX;
        AimState.stickScreenY[p] = targetY;
        try {
            return onEnterImpl(p, mode, player, src, targetX, targetY, centerX, centerY);
        } catch (Throwable t) {
            fail("onEnter", t);
            AimState.resetPlayer(p);
            return false;
        } finally {
            near.clear();
        }
    }

    private static boolean onEnterImpl(int p, AimingMode mode, IsoPlayer player, Vector2 src, float targetX, float targetY,
                                       float centerX, float centerY) {
        Tuning tune = AimState.tuning[p];
        // solo modo preciso con arma a distancia (en los modos "fixed" vanilla ignora el target)
        if (!tune.enabled || AimState.suppressed[p] || mode == null || src == null
                || mode.fixedAtMinDistance || !mode.name().startsWith("RANGED")
                || !(player.getPrimaryHandItem() instanceof HandWeapon weapon) || !weapon.isRanged()) {
            AimState.lockId[p] = -1;
            return false;
        }

        AimState.aiming[p] = true;
        // lerpAiming recibe el MISMO Vector2 como origen y como resultado: en onExit el origen ya se perdio
        AimState.srcX[p] = src.x;
        AimState.srcY[p] = src.y;

        // ---- curva polar del stick (1.0 = vanilla) ----
        float tx = targetX;
        float ty = targetY;
        if (tune.curve < 0.999F || tune.curve > 1.001F) {
            float hx = Math.max(1F, centerX);
            float hy = Math.max(1F, centerY);
            float ax = (tx - centerX) / hx;
            float ay = (ty - centerY) / hy;
            float r = (float) Math.sqrt(ax * ax + ay * ay);
            if (r > 1.0E-4F) {
                float s = (float) Math.pow(Math.min(r, 1.5F), tune.curve) / r;
                tx = centerX + ax * s * hx;
                ty = centerY + ay * s * hy;
            }
        }
        outTargetX = tx;
        outTargetY = ty;
        boolean changed = (tx != targetX) || (ty != targetY);

        IsoCell cell = player.getCell();
        ArrayList<IsoZombie> list = cell == null ? null : cell.getZombieList();
        PlayerCamera cam = IsoCamera.cameras[p];
        if (list == null || list.isEmpty() || cam == null) {
            AimState.lockId[p] = -1;
            AimState.stickyId[p] = -1;
            return changed;
        }

        float range = Math.max(1F, weapon.getMaxRange() * weapon.getRangeMod(player));
        if (tune.lockOn && lockOn(p, tune, player, list, cam, range, tx - centerX, ty - centerY, centerX, centerY)) return true;
        AimState.lockId[p] = -1;
        return softSnap(p, tune, player, list, cam, range, tx, ty) || changed;
    }

    /** Lock-on estilo B41: el blanco mas alineado con el stick. dx, dy: hacia donde apunta el stick. */
    private static boolean lockOn(int p, Tuning tune, IsoPlayer player, ArrayList<IsoZombie> list, PlayerCamera cam,
                                  float range, float dx, float dy, float centerX, float centerY) {
        float mag = (float) Math.sqrt(dx * dx + dy * dy);
        if (mag / Math.max(1F, Math.min(centerX, centerY)) < 0.08F) return false;
        float dirX = dx / mag;
        float dirY = dy / mag;
        double cone = Math.toRadians(tune.lockCone);
        float cosCone = (float) Math.cos(cone);
        float cosKeep = (float) Math.cos(Math.min(Math.PI / 2.2, cone * 1.6));
        float zoom = zoomOf(cam);
        float vpW = IsoCamera.getScreenWidth(p);
        float vpH = IsoCamera.getScreenHeight(p);
        float px = player.getX();
        float py = player.getY();
        float pz = player.getZ();
        float range2 = range * range;
        int prevLock = AimState.lockId[p];

        // 1) toda la lista, con la posicion de los pies
        for (int i = 0, n = list.size(); i < n; ++i) {
            IsoZombie z = list.get(i);
            if (z == null) continue;
            float x = z.getX();
            float y = z.getY();
            float h = z.getZ();
            float d2 = (x - px) * (x - px) + (y - py) * (y - py);
            if (d2 > range2 || d2 < 0.04F || Math.abs(h - pz) > tune.maxLevels) continue;
            boolean sticky = z.getID() == prevLock;
            float feetX = toScreenX(cam, zoom, x, y, h);
            float feetY = toScreenY(cam, zoom, x, y, h);
            if (feetX < -64F || feetX > vpW + 64F || feetY < -64F || feetY > vpH + 256F) continue; // el torso queda mas arriba
            float cosA = cosTo(feetX - centerX, feetY - centerY, dirX, dirY);
            if (cosA < (sticky ? cosKeep : cosCone) - 0.15F || !isValidTarget(z)) continue;
            near.offer(z, sticky ? -1F : d2); // el que ya estaba fijado siempre entra
        }

        // 2) los mas cercanos, con el punto de impacto 3D (torso / cabeza / cuerpo tirado)
        IsoZombie best = null;
        float bestScore = Float.MAX_VALUE;
        float bestSX = 0F;
        float bestSY = 0F;
        for (int i = 0, n = near.size(); i < n; ++i) {
            IsoZombie z = near.get(i);
            aimPoint(z, tune.lockHead, bone1);
            float sx = toScreenX(cam, zoom, bone1.x, bone1.y, bone1.z);
            float sy = toScreenY(cam, zoom, bone1.x, bone1.y, bone1.z);
            if (sx < 0F || sy < 0F || sx > vpW || sy > vpH) continue;
            boolean sticky = z.getID() == prevLock;
            float cosA = cosTo(sx - centerX, sy - centerY, dirX, dirY);
            if (cosA < (sticky ? cosKeep : cosCone)) continue;
            float ddx = z.getX() - px;
            float ddy = z.getY() - py;
            float score = (float) Math.acos(Math.max(-1F, Math.min(1F, cosA)))
                    + 0.45F * (float) Math.sqrt(ddx * ddx + ddy * ddy) / range;
            if (sticky) score *= 0.55F;
            // la linea de vision es lo mas caro: solo si ademas seria el elegido
            if (score >= bestScore || !player.CanSee(z)) continue;
            bestScore = score;
            best = z;
            bestSX = sx;
            bestSY = sy;
        }
        if (best == null) return false;
        AimState.lockId[p] = best.getID();
        AimState.stickyId[p] = best.getID();
        AimState.lockScreenX[p] = bestSX;
        AimState.lockScreenY[p] = bestSY;
        AimState.pendingLock[p] = true;
        outTargetX = bestSX;
        outTargetY = bestSY;
        return true;
    }

    /** Soft-snap (zonas del mod original): frena el reticulo cuando esta sobre un zombie. */
    private static boolean softSnap(int p, Tuning tune, IsoPlayer player, ArrayList<IsoZombie> list, PlayerCamera cam,
                                    float range, float tx, float ty) {
        float srcX = AimState.srcX[p];
        float srcY = AimState.srcY[p];
        float zoom = zoomOf(cam);
        float px = player.getX();
        float py = player.getY();
        float pz = player.getZ();
        float range2 = range * range;
        int prevSticky = AimState.stickyId[p];
        IsoZombie hit = null;
        boolean hitHead = false;
        float hitD2 = Float.MAX_VALUE;
        for (int i = 0, n = list.size(); i < n; ++i) {
            IsoZombie z = list.get(i);
            if (z == null) continue;
            float x = z.getX();
            float y = z.getY();
            float h = z.getZ();
            float d2 = (x - px) * (x - px) + (y - py) * (y - py);
            if (d2 > range2 || Math.abs(h - pz) > tune.maxLevels) continue;
            boolean sticky = z.getID() == prevSticky;
            if (!sticky && d2 >= hitD2) continue; // con zonas superpuestas gana el mas cercano
            float anchorX = toScreenX(cam, zoom, x, y, h);
            float anchorY = toScreenY(cam, zoom, x, y, h);
            // altura del sprite en pantalla ~ 1 nivel de alto (personaje parado)
            float spriteH = anchorY - toScreenY(cam, zoom, x, y, h + 0.75F);
            if (spriteH < 10F) spriteH = 80F / zoom;
            // lejos de cualquier zona de este zombie: ni huesos ni linea de vision
            if (Math.abs(srcX - anchorX) > spriteH * 1.5F || Math.abs(srcY - anchorY) > spriteH * 2.5F) continue;
            if (!isValidTarget(z)) continue;

            boolean inHead = false;
            if (z.isStanding() && headPoint(z, bone2)) {
                inHead = Math.abs(srcX - toScreenX(cam, zoom, bone2.x, bone2.y, bone2.z)) <= spriteH * tune.headWidth
                        && Math.abs(srcY - toScreenY(cam, zoom, bone2.x, bone2.y, bone2.z)) <= spriteH * tune.headHeight;
            }
            boolean inBody = Math.abs(srcX - anchorX) <= spriteH * tune.bodyWidth * 0.5F
                    && srcY >= anchorY - spriteH * tune.bodyHeight && srcY <= anchorY + spriteH * tune.bodyDown;
            if (!inHead && !inBody || !player.CanSee(z)) continue;
            hit = z;
            hitHead = inHead;
            hitD2 = d2;
            // tracking: cuanto se movio el zombie en pantalla desde el frame anterior
            float trackX = anchorX - toScreenX(cam, zoom, z.getLastX(), z.getLastY(), z.getLastZ());
            float trackY = anchorY - toScreenY(cam, zoom, z.getLastX(), z.getLastY(), z.getLastZ());
            AimState.pendingTrack[p] = Math.abs(trackX) < 40F && Math.abs(trackY) < 40F;
            AimState.pendingTrackDX[p] = trackX;
            AimState.pendingTrackDY[p] = trackY;
            if (sticky) break;
        }

        AimState.stickyId[p] = hit == null ? -1 : hit.getID();
        if (hit == null) return false;
        float slowX = 1F - (hitHead ? tune.assistHead : tune.assistX);
        float slowY = 1F - (hitHead ? tune.assistHead : tune.assistY);
        if (!hitHead && ty < srcY) slowY = 1F - (1F - slowY) * (1F - tune.upResist);
        outTargetX = srcX + (tx - srcX) * slowX;
        outTargetY = srcY + (ty - srcY) * slowY;
        return true;
    }

    // ------------------------------------------------------------------ onExit
    public static void onExit(IsoPlayer player, float centerX, float centerY, Vector2 out) {
        if (disabledByErrors || player == null || out == null) return;
        int p = AimState.idx(player.getIndex());
        if (p < 0 || !AimState.aiming[p]) return;
        try {
            Tuning tune = AimState.tuning[p];
            long now = System.currentTimeMillis();
            long last = AimState.lastFrameMs[p];
            float dt = last == 0L ? 0.016F : Math.max(0.005F, Math.min(0.05F, (now - last) / 1000.0F));
            AimState.lastFrameMs[p] = now;
            float srcX = AimState.srcX[p];
            float srcY = AimState.srcY[p];

            if (AimState.pendingLock[p]) {
                // B41: el reticulo va rapido hacia el blanco elegido (y lo sigue si se mueve)
                float k = Math.min(1F, tune.lockSnap * (dt / 0.016F));
                out.x = srcX + (AimState.lockScreenX[p] - srcX) * k;
                out.y = srcY + (AimState.lockScreenY[p] - srcY) * k;
                return;
            }

            if (tune.recenter > 0.001F) {
                float dx = out.x - srcX;
                float dy = out.y - srcY;
                float ux = centerX - srcX;
                float uy = centerY - srcY;
                float len = (float) Math.sqrt(ux * ux + uy * uy);
                if (len > 0.001F) {
                    ux /= len;
                    uy /= len;
                    float radial = dx * ux + dy * uy;
                    if (radial > 0F) {
                        out.x -= ux * radial * tune.recenter;
                        out.y -= uy * radial * tune.recenter;
                    }
                }
            }
            if (AimState.pendingTrack[p]) {
                out.x += AimState.pendingTrackDX[p] * tune.track;
                out.y += AimState.pendingTrackDY[p] * tune.track;
            }
        } catch (Throwable t) {
            fail("onExit", t);
        }
    }

    // ------------------------------------------------------------------ helpers
    private static boolean isValidTarget(IsoZombie z) {
        if (z == null || z.isDead()) return false;
        if (z.getCurrentSquare() == null) return false;
        if (z.isFakeDead() || z.isReanimatedForGrappleOnly()) return false;
        return true;
    }

    /** Proyeccion mundo -> pixeles relativos al viewport del jugador (mismo espacio que el reticulo). */
    static float toScreenX(PlayerCamera cam, float zoom, float x, float y, float z) {
        return (IsoUtils.XToScreen(x + cam.fixJigglyModelsSquareX, y + cam.fixJigglyModelsSquareY, z, 0) - cam.getOffX()) / zoom;
    }

    static float toScreenY(PlayerCamera cam, float zoom, float x, float y, float z) {
        return (IsoUtils.YToScreen(x + cam.fixJigglyModelsSquareX, y + cam.fixJigglyModelsSquareY, z, 0) - cam.getOffY()) / zoom;
    }

    private static float zoomOf(PlayerCamera cam) {
        return cam.zoom <= 0F ? 1F : cam.zoom;
    }

    /** Coseno del angulo entre (vx, vy) y la direccion del stick; pegado al centro cuenta como alineado. */
    private static float cosTo(float vx, float vy, float dirX, float dirY) {
        float len = (float) Math.sqrt(vx * vx + vy * vy);
        return len < 4F ? 1F : (vx * dirX + vy * dirY) / len;
    }

    /** Punto a apuntar: pecho si esta parado (o cabeza si la opcion lo pide), columna si esta en el piso. */
    private static void aimPoint(IsoZombie z, boolean head, Vector3 out) {
        boolean standing = z.isStanding() && !z.isProne() && !z.isCrawling();
        if (standing && head && headPoint(z, out)) return;
        CombatManager.getBoneWorldPos(z, "Bip01_Spine", out);
        if (!finite(out)) {
            out.set(z.getX(), z.getY(), z.getZ() + (standing ? 0.45F : 0.05F));
        } else if (standing && headPoint(z, bone2)) {
            // pecho = 60% del camino entre columna baja y cabeza
            out.set(out.x + (bone2.x - out.x) * 0.6F, out.y + (bone2.y - out.y) * 0.6F, out.z + (bone2.z - out.z) * 0.6F);
        }
    }

    private static boolean headPoint(IsoZombie z, Vector3 out) {
        CombatManager.getBoneWorldPos(z, "Bip01_Head", out);
        if (!finite(out)) return false;
        out.z += 0.06F; // el hueso "Head" esta en el cuello
        return true;
    }

    private static boolean finite(Vector3 v) {
        return !Float.isNaN(v.x) && !Float.isNaN(v.y) && !Float.isNaN(v.z)
                && !Float.isInfinite(v.x) && !Float.isInfinite(v.y) && !Float.isInfinite(v.z);
    }

    private static void fail(String where, Throwable t) {
        errors++;
        if (errors <= 5) {
            System.err.println("[LX_SplitAim] error en " + where + ": " + t);
            t.printStackTrace();
        }
        if (errors >= 50 && !disabledByErrors) {
            disabledByErrors = true;
            System.err.println("[LX_SplitAim] demasiados errores: aim assist desactivado hasta reiniciar (el juego sigue normal).");
        }
    }
}
