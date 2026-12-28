package lx.splitaim;

/**
 * Ajustes del aim assist de UN jugador. Los valores de abajo son los del perfil "Normal" de
 * LXSplitAim_Options.lua: rigen hasta que Lua manda los elegidos (la prueba compara los dos).
 */
public final class Tuning {
    public boolean enabled = true;

    // lock-on estilo B41: el stick elige al zombie en esa direccion y el reticulo se posa sobre su
    // cuerpo proyectado en 3D (resuelve solo la altura / nivel / piso).
    public boolean lockOn = true;
    public boolean lockHead = false;
    public float lockCone = 28.0F;
    public float lockSnap = 0.35F;
    /** Diferencia de altura maxima, en pisos. Vale para el lock-on y para el soft-snap. */
    public float maxLevels = 3.3F;

    // soft-snap: fuerza del iman (0 = nada, 1 = clavado) y tamano de las zonas, como fraccion de
    // la altura del zombie en pantalla
    public float assistX = 0.65F;
    public float assistY = 0.75F;
    public float assistHead = 0.95F;
    public float upResist = 0.70F;
    public float track = 1.0F;
    public float bodyWidth = 0.40F;
    public float bodyHeight = 0.45F;
    public float bodyDown = 0.15F;
    public float headWidth = 0.05F;
    public float headHeight = 0.05F;

    public float recenter = 0.0F;
    public float curve = 1.0F;

    /** Devuelve false si no existe un ajuste con ese nombre. */
    public boolean set(String name, float v) {
        switch (name) {
            case "enabled": enabled = v != 0F; return true;
            case "lockOn": lockOn = v != 0F; return true;
            case "lockHead": lockHead = v != 0F; return true;
            case "lockCone": lockCone = clamp(v, 5F, 60F); return true;
            case "lockSnap": lockSnap = clamp(v, 0.05F, 1F); return true;
            case "maxLevels": maxLevels = clamp(v, 0F, 3.3F); return true;
            case "assistX": assistX = clamp(v, 0F, 1F); return true;
            case "assistY": assistY = clamp(v, 0F, 1F); return true;
            case "assistHead": assistHead = clamp(v, 0F, 1F); return true;
            case "upResist": upResist = clamp(v, 0F, 1F); return true;
            case "track": track = clamp(v, 0F, 1F); return true;
            case "bodyWidth": bodyWidth = clamp(v, 0F, 2F); return true;
            case "bodyHeight": bodyHeight = clamp(v, 0F, 2F); return true;
            case "bodyDown": bodyDown = clamp(v, 0F, 1F); return true;
            case "headWidth": headWidth = clamp(v, 0F, 0.5F); return true;
            case "headHeight": headHeight = clamp(v, 0F, 0.5F); return true;
            case "recenter": recenter = clamp(v, 0F, 0.95F); return true;
            case "curve": curve = clamp(v, 0.5F, 3F); return true;
            default: return false;
        }
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
