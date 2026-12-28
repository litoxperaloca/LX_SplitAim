--[[
    LX_SplitAim - opciones (Menu principal -> Opciones -> MODS -> "LX Split Aim").
    Usa PZAPI.ModOptions (B42). Los valores se guardan solos.

    Cada jugador elige un perfil: Apagado, Suave, Normal, Fuerte o "A medida", que usa los
    controles de abajo. Lo que no es fuerza (tipo de fijado, pisos, marcador) vale para todos.
]]

if not PZAPI or not PZAPI.ModOptions then return end

LXSplitAim = LXSplitAim or {}
local M = LXSplitAim

local OFF, SOFT, NORMAL, STRONG, CUSTOM = 1, 2, 3, 4, 5

-- Las claves son los nombres de Tuning.java. NORMAL tiene que ser igual a sus valores iniciales.
M.PRESETS = {
    [SOFT] = { lockCone = 18, lockSnap = 0.20, assistX = 0.35, assistY = 0.45, assistHead = 0.60, upResist = 0.70,
        track = 0.60, bodyWidth = 0.30, bodyHeight = 0.40, bodyDown = 0.10, headWidth = 0.04, headHeight = 0.04,
        recenter = 0, curve = 1 },
    [NORMAL] = { lockCone = 28, lockSnap = 0.35, assistX = 0.65, assistY = 0.75, assistHead = 0.95, upResist = 0.70,
        track = 1, bodyWidth = 0.40, bodyHeight = 0.45, bodyDown = 0.15, headWidth = 0.05, headHeight = 0.05,
        recenter = 0, curve = 1 },
    [STRONG] = { lockCone = 42, lockSnap = 0.70, assistX = 0.80, assistY = 0.90, assistHead = 0.95, upResist = 0.70,
        track = 1, bodyWidth = 0.60, bodyHeight = 0.60, bodyDown = 0.25, headWidth = 0.08, headHeight = 0.08,
        recenter = 0, curve = 1 },
}

local opts = PZAPI.ModOptions:create("LXSplitAim", getText("UI_LXSA_name"))
if type(lxsa_isLoaded) ~= "function" then opts:addDescription(getText("UI_LXSA_no_java")) end
opts:addDescription(getText("UI_LXSA_desc"))
opts:addSeparator()

local tEnable = opts:addTickBox("ENABLED", getText("UI_LXSA_enable"), true, getText("UI_LXSA_enable_tip"))
local profiles = {}
for n = 1, 4 do
    local combo = opts:addComboBox("PROFILE_" .. n, getText("UI_LXSA_profile", tostring(n)), getText("UI_LXSA_profile_tip"))
    for index, name in ipairs({ "off", "soft", "normal", "strong", "custom" }) do
        combo:addItem(getText("UI_LXSA_profile_" .. name), index == CUSTOM)
    end
    profiles[n] = combo
end
opts:addSeparator()

local tLock   = opts:addTickBox("LOCK_ON", getText("UI_LXSA_lock"), true, getText("UI_LXSA_lock_tip"))
local tHead   = opts:addTickBox("LOCK_HEAD", getText("UI_LXSA_head"), false, getText("UI_LXSA_head_tip"))
local sLevels = opts:addSlider("LOCK_LEVELS", getText("UI_LXSA_levels"), 0, 3, 1, 3, getText("UI_LXSA_levels_tip"))
local tMarker = opts:addTickBox("LOCK_MARKER", getText("UI_LXSA_marker"), true, getText("UI_LXSA_marker_tip"))

-- Perfil "A medida": { clave de Tuning.java, id guardado, texto, min, max, paso }. El valor de fabrica es el de NORMAL.
opts:addTitle(getText("UI_LXSA_custom_title"))
local sliders = {}
for _, row in ipairs({
    { "lockCone", "LOCK_CONE", "cone", 10, 50, 1 },
    { "lockSnap", "LOCK_SNAP", "snap", 0.10, 1.00, 0.05 },
    { "assistX", "ASSIST_X", "assist_x", 0.00, 1.00, 0.05, "assist_tip" },
    { "assistY", "ASSIST_Y", "assist_y", 0.00, 1.00, 0.05, "assist_tip" },
    { "assistHead", "ASSIST_HEAD", "assist_head", 0.00, 1.00, 0.05, "assist_tip" },
    { "upResist", "UP_RESIST", "up", 0.00, 1.00, 0.05 },
    { "track", "TRACK", "track", 0.00, 1.00, 0.05 },
    { "bodyWidth", "HITBOX_WIDTH", "body_w", 0.10, 2.00, 0.05, "zone_tip" },
    { "bodyHeight", "HITBOX_HEIGHT", "body_h", 0.10, 2.00, 0.05, "zone_tip" },
    { "bodyDown", "HITBOX_DOWN", "body_d", 0.00, 1.00, 0.05, "zone_tip" },
    { "headWidth", "HEAD_W", "head_w", 0.00, 0.50, 0.01, "zone_tip" },
    { "headHeight", "HEAD_H", "head_h", 0.00, 0.50, 0.01, "zone_tip" },
    -- id nuevo a proposito: RECENTER_RESIST guardaba 0.9 y no hacia nada
    { "recenter", "RECENTER", "recenter", 0.00, 0.90, 0.05 },
    { "curve", "CURVE", "curve", 0.50, 3.00, 0.05 },
}) do
    sliders[row[1]] = opts:addSlider(row[2], getText("UI_LXSA_" .. row[3]), row[4], row[5], row[6],
        M.PRESETS[NORMAL][row[1]], getText("UI_LXSA_" .. (row[7] or row[3] .. "_tip")))
end

local function applyEnabledState(on)
    for _, o in ipairs({ tLock, tHead, sLevels, tMarker }) do o:setEnabled(on) end
    for _, o in ipairs(profiles) do o:setEnabled(on) end
    for _, o in pairs(sliders) do o:setEnabled(on) end
end

tEnable.onChange = function(_, value) applyEnabledState(value == true) end

-- Lo que le toca a ese jugador (0 a 3), con los nombres de Tuning.java.
function M.tuningFor(playerNum)
    local master = tEnable:getValue() == true
    local profile = profiles[playerNum + 1]:getValue()
    local levels = sLevels:getValue()
    local result = {
        enabled = (master and profile ~= OFF) and 1 or 0,
        lockOn = tLock:getValue() == true and 1 or 0,
        lockHead = tHead:getValue() == true and 1 or 0,
        maxLevels = levels + 0.3,
    }
    local preset = M.PRESETS[profile]
    for key, slider in pairs(sliders) do result[key] = preset and preset[key] or slider:getValue() end
    return result
end

opts.apply = function()
    M.showMarker = tMarker:getValue() == true
    for playerNum = 0, 3 do
        local tuning = M.tuningFor(playerNum)
        M.enabled = M.enabled or {}
        M.enabled[playerNum] = tuning.enabled == 1
        if type(lxsa_set) == "function" then
            for key, value in pairs(tuning) do lxsa_set(playerNum, key, value) end
        end
    end
    applyEnabledState(tEnable:getValue() == true)
end

-- PZAPI no llama apply() al cargar: lo forzamos al entrar al menu y al iniciar partida.
Events.OnMainMenuEnter.Add(function() opts:apply() end)
Events.OnGameStart.Add(function() opts:apply() end)
