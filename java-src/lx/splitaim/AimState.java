package lx.splitaim;

import se.krka.kahlua.integration.annotations.LuaMethod;

/**
 * Estado del aim assist, separado POR JUGADOR (0..3), y las funciones que ve Lua (lxsa_*).
 *
 * Fork split-screen de "[B42] Controller Aim Assist" (MIT, "Here to Suffer not for Fun").
 * El original guardaba aimGranted / suppressed / sticky target / curva como campos
 * globales: en split-screen cada OnPlayerUpdate pisaba el estado del otro jugador.
 */
public final class AimState {
    private AimState() {}

    public static final int MAX_PLAYERS = 4;

    /** Lo que eligio cada jugador en las opciones. */
    public static final Tuning[] tuning = { new Tuning(), new Tuning(), new Tuning(), new Tuning() };

    // ---------------- lo escribe Lua cada tick ----------------
    public static final boolean[] suppressed = new boolean[MAX_PLAYERS];
    public static final boolean[] aimGranted = new boolean[MAX_PLAYERS];

    // ---------------- runtime (solo Java) ----------------
    public static final int[] stickyId = filled(-1);
    public static final int[] lockId = filled(-1);
    public static final boolean[] aiming = new boolean[MAX_PLAYERS];
    public static final long[] lastFrameMs = new long[MAX_PLAYERS];

    // calculado en onEnter, consumido en onExit de la MISMA llamada (mismo hilo)
    public static final float[] srcX = new float[MAX_PLAYERS];
    public static final float[] srcY = new float[MAX_PLAYERS];
    public static final boolean[] pendingTrack = new boolean[MAX_PLAYERS];
    public static final float[] pendingTrackDX = new float[MAX_PLAYERS];
    public static final float[] pendingTrackDY = new float[MAX_PLAYERS];
    public static final boolean[] pendingLock = new boolean[MAX_PLAYERS];
    public static final float[] lockScreenX = new float[MAX_PLAYERS];
    public static final float[] lockScreenY = new float[MAX_PLAYERS];
    // punto que marca el stick segun el juego (AimingReticle), antes de cualquier ayuda y en cualquier modo de punteria
    public static final float[] stickScreenX = {Float.NaN, Float.NaN, Float.NaN, Float.NaN};
    public static final float[] stickScreenY = {Float.NaN, Float.NaN, Float.NaN, Float.NaN};

    private static int[] filled(int v) {
        int[] a = new int[MAX_PLAYERS];
        java.util.Arrays.fill(a, v);
        return a;
    }

    /** Indice valido 0..3 o -1. */
    public static int idx(double p) {
        int i = (int) p;
        return (i >= 0 && i < MAX_PLAYERS) ? i : -1;
    }

    /** Lo de esta llamada; el blanco elegido se conserva. */
    static void beginFrame(int p) {
        aiming[p] = false;
        pendingTrack[p] = false;
        pendingLock[p] = false;
    }

    public static void resetPlayer(int p) {
        if (p < 0 || p >= MAX_PLAYERS) return;
        beginFrame(p);
        stickyId[p] = -1;
        lockId[p] = -1;
    }

    // ======================= API Lua (globales) =======================
    // Los numeros llegan desde Lua como double: se castean aca.
    // lxsa_isLocked, lxsa_getLockScreenX/Y y lxsa_getStickScreenX/Y las usa tambien LX_GunworksSplit.

    @LuaMethod(name = "lxsa_isLoaded", global = true)
    public static boolean isLoaded() { return true; }

    /** Cambia un ajuste de un jugador (nombres en Tuning). Los si/no van como 1 o 0. */
    @LuaMethod(name = "lxsa_set", global = true)
    public static boolean set(double player, String name, double value) {
        int p = idx(player);
        return p >= 0 && name != null && tuning[p].set(name, (float) value);
    }

    @LuaMethod(name = "lxsa_setSuppressed", global = true)
    public static void setSuppressed(double player, boolean v) {
        int p = idx(player);
        if (p >= 0) suppressed[p] = v;
    }

    @LuaMethod(name = "lxsa_setAimGranted", global = true)
    public static void setAimGranted(double player, boolean v) {
        int p = idx(player);
        if (p >= 0) aimGranted[p] = v;
    }

    @LuaMethod(name = "lxsa_resetPlayer", global = true)
    public static void resetPlayerLua(double player) { resetPlayer(idx(player)); }

    @LuaMethod(name = "lxsa_isLocked", global = true)
    public static boolean isLocked(double player) {
        int p = idx(player);
        return p >= 0 && aiming[p] && lockId[p] >= 0;
    }

    @LuaMethod(name = "lxsa_getLockScreenX", global = true)
    public static double getLockScreenX(double player) {
        int p = idx(player);
        return p >= 0 ? lockScreenX[p] : Double.NaN;
    }

    @LuaMethod(name = "lxsa_getLockScreenY", global = true)
    public static double getLockScreenY(double player) {
        int p = idx(player);
        return p >= 0 ? lockScreenY[p] : Double.NaN;
    }

    /** Relativo a la mitad de pantalla del jugador, como getLockScreenX. NaN si todavia no apunto con mando. */
    @LuaMethod(name = "lxsa_getStickScreenX", global = true)
    public static double getStickScreenX(double player) {
        int p = idx(player);
        return p >= 0 ? stickScreenX[p] : Double.NaN;
    }

    @LuaMethod(name = "lxsa_getStickScreenY", global = true)
    public static double getStickScreenY(double player) {
        int p = idx(player);
        return p >= 0 ? stickScreenY[p] : Double.NaN;
    }
}
