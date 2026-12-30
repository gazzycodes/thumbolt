package com.urujlabs.thumbolt.look

import java.util.Random

/** The looks that come with the app. Each one changes shape, material, movement and sound, not only colors. */
object Looks {
    private fun look(name: String, family: String, about: String, vararg p: Pair<String, Any>): Look {
        val m = HashMap<String, Any>()
        for ((k, x) in p) {
            val f = Look.FIELD[k] ?: error("no field $k in $name")
            m[k] = when (f.kind) { Field.Kind.COLOR -> Colors.parse(x as String)!!; Field.Kind.RANGE -> (x as Number).toFloat(); else -> x }
        }
        return Look(name.lowercase().replace(' ', '-'), name, m, family, about)
    }
    /** Fewer words for the parts every look sets: background, keys, letters, accents. */
    private fun base(bg1: String, bg2: String, bg3: String, key: String, act: String, text: String, actText: String, hint: String, accent: String, accent2: String, on: String) =
        arrayOf<Pair<String, Any>>("bg1" to bg1, "bg2" to bg2, "bg3" to bg3, "key" to key, "act" to act, "text" to text, "actText" to actText, "hint" to hint, "accent" to accent, "accent2" to accent2, "onAccent" to on)

    val ALL: List<Look> = listOf(
        look("Afterglow", "Futuristic", "Glass keys over a slow aurora. The faster you go, the brighter it gets.",
            *base("#080B16", "#1D2B6B", "#6A2BA8", "#8FA6FF", "#5A6BB8", "#F2F5FF", "#C6D2FF", "#93A2DB", "#7FA2FF", "#D26BFF", "#0A0E1C"),
            "bgKind" to "aurora", "bgForce" to 0.85, "bgLive" to 0.8, "fill" to "glass", "keyA" to 0.15, "actA" to 0.12, "radius" to 0.36, "line" to 0.3, "lineC" to "#8FA6FF", "depth" to 0.6, "glow" to 0.75, "ripple" to 0.35, "trail" to 0.6, "sparks" to 0.2, "edge" to 0.6, "press" to "sink", "sound" to "soft"),
        look("Night city", "Futuristic", "Neon tubes over a grid that runs to the horizon.",
            *base("#0A0414", "#2B0A4A", "#FF2E88", "#22103F", "#170829", "#FDF0FF", "#6BF3FF", "#C58BE8", "#FF3D9A", "#35E8FF", "#1A0016"),
            "bgKind" to "grid", "bgForce" to 0.8, "bgLive" to 0.9, "shape" to "cut", "radius" to 0.3, "fill" to "neon", "keyA" to 0.72, "actA" to 0.72, "line" to 0.45, "lineC" to "#FF3D9A", "depth" to 0.7, "font" to "condensed", "bold" to true, "textGlow" to 0.35, "press" to "flash", "glow" to 0.8, "trail" to 0.7, "sparks" to 0.4, "spark" to "streaks", "edge" to 0.8, "ripple" to 0.0, "sound" to "synth"),
        look("Console", "Futuristic", "A green terminal. Letters lift off the keys as you type.",
            *base("#020A05", "#06210F", "#0C4A22", "#07170D", "#04100A", "#7CFFAB", "#3FD477", "#2F9A58", "#4CFF8E", "#B6FF5C", "#02140A"),
            "bgKind" to "lines", "bgForce" to 0.6, "bgLive" to 0.4, "shape" to "square", "fill" to "outline", "line" to 0.25, "lineC" to "#1D6E3C", "font" to "mono", "size" to 0.42, "textGlow" to 0.5, "press" to "invert", "bubble" to false, "letters" to 0.8, "glow" to 0.2, "ripple" to 0.0, "trail" to 0.0, "sparks" to 0.3, "spark" to "squares", "edge" to 0.2, "fxColor" to "one", "sound" to "pixel"),
        look("Orbit", "Futuristic", "Round keys among stars. Every tap sends a ring through its neighbors.",
            *base("#05060F", "#121A38", "#FFB86B", "#1A2140", "#0F142B", "#F3F0E6", "#FFC98A", "#8690B8", "#FFB25C", "#6BC7FF", "#1B1204"),
            "bgKind" to "stars", "bgForce" to 0.9, "bgLive" to 0.7, "shape" to "circle", "gapX" to 0.06, "gapY" to 0.06, "keyA" to 0.65, "actA" to 0.6, "line" to 0.2, "lineC" to "#5468A8", "font" to "medium", "press" to "shrink", "wave" to 0.7, "ripple" to 0.7, "trail" to 0.2, "sparks" to 0.25, "spark" to "stars", "edge" to 0.1, "sound" to "marble"),
        look("Hologram", "Futuristic", "Slanted panels that shift through every color.",
            *base("#0C1016", "#16323F", "#5A2A66", "#B8F4FF", "#7FC9DE", "#F4FEFF", "#B8F4FF", "#7FB4C2", "#5CF2FF", "#FF7AE0", "#04161A"),
            "bgKind" to "rays", "bgForce" to 0.6, "bgLive" to 0.7, "shape" to "slant", "radius" to 0.25, "fill" to "glass", "keyA" to 0.11, "actA" to 0.08, "line" to 0.35, "lineC" to "#5CF2FF", "font" to "light", "press" to "tilt", "fxColor" to "rainbow", "glow" to 0.6, "ripple" to 0.4, "trail" to 0.8, "sparks" to 0.0, "edge" to 0.7, "sound" to "laser"),
        look("Circuit", "Futuristic", "Copper tracks on a dark board. Sparks jump when you press.",
            *base("#04140F", "#0B3B2C", "#D8914A", "#0C2A20", "#08201A", "#F5E3C6", "#E9A860", "#8FA88F", "#F0A24E", "#5CE8A8", "#1C0E00"),
            "bgKind" to "circuit", "bgForce" to 0.7, "bgLive" to 0.7, "shape" to "cut", "radius" to 0.22, "fill" to "flat", "keyA" to 0.85, "actA" to 0.85, "line" to 0.3, "lineC" to "#9A6A38", "font" to "mono", "press" to "flash", "glow" to 0.5, "trail" to 0.7, "ripple" to 0.0, "sparks" to 0.6, "spark" to "embers", "edge" to 0.2, "sound" to "clack"),
        look("Hive", "Futuristic", "Six-sided keys in warm light.",
            *base("#120C02", "#3A2704", "#FFC533", "#33240A", "#231803", "#FFF1CC", "#FFCF5C", "#B69450", "#FFC533", "#FF7A2E", "#1C1200"),
            "bgKind" to "glow", "bgForce" to 0.7, "bgLive" to 0.6, "shape" to "hex", "gapX" to 0.05, "gapY" to 0.03, "keyA" to 0.9, "actA" to 0.9, "line" to 0.2, "lineC" to "#7A5A18", "font" to "medium", "press" to "sink", "wave" to 0.5, "glow" to 0.7, "ripple" to 0.3, "trail" to 0.0, "sparks" to 0.2, "edge" to 0.4, "sound" to "wood"),
        look("Lava", "Futuristic", "Cold rock on top, fire underneath. It heats up with your speed.",
            *base("#0D0706", "#4A0F05", "#FF6A1F", "#1E1412", "#150D0B", "#FFE9DC", "#FF9C66", "#A87864", "#FF6A2B", "#FFC83D", "#1F0700"),
            "bgKind" to "waves", "bgForce" to 0.9, "bgLive" to 1.0, "shape" to "round", "radius" to 0.18, "fill" to "raised", "keyA" to 0.94, "actA" to 0.94, "depth" to 0.5, "press" to "sink", "fxColor" to "speed", "glow" to 0.9, "ripple" to 0.2, "trail" to 0.3, "sparks" to 0.6, "spark" to "embers", "edge" to 0.9, "sound" to "thock"),

        look("Plain dark", "Calm", "Quiet and fast. No effects at all.",
            *base("#121316", "#121316", "#121316", "#2A2C31", "#1D1F23", "#F1F2F4", "#B9BDC6", "#8B909B", "#8AB4F8", "#8AB4F8", "#0B1A33"),
            "bgKind" to "solid", "keyA" to 1.0, "actA" to 1.0, "radius" to 0.2, "bgLive" to 0.0, "glow" to 0.0, "ripple" to 0.0, "trail" to 0.0, "sparks" to 0.0, "edge" to 0.0, "press" to "flash", "fadeMs" to 0.15, "sound" to "soft"),
        look("Plain light", "Calm", "Quiet and fast, for daytime.",
            *base("#E6E9EE", "#E6E9EE", "#E6E9EE", "#FFFFFF", "#CDD3DC", "#16181D", "#3A4150", "#6A7282", "#1A62D6", "#1A62D6", "#FFFFFF"),
            "bgKind" to "solid", "keyA" to 1.0, "actA" to 1.0, "radius" to 0.2, "bgLive" to 0.0, "glow" to 0.0, "ripple" to 0.0, "trail" to 0.0, "sparks" to 0.0, "edge" to 0.0, "press" to "flash", "fadeMs" to 0.15, "sound" to "soft"),
        look("Only letters", "Calm", "Nothing but letters on black. Kind to OLED screens.",
            *base("#000000", "#000000", "#000000", "#000000", "#000000", "#FFFFFF", "#9A9A9A", "#5E5E5E", "#FFFFFF", "#9FB4FF", "#000000"),
            "bgKind" to "solid", "shape" to "none", "keyA" to 0.0, "actA" to 0.0, "font" to "light", "size" to 0.52, "press" to "grow", "glow" to 0.35, "ripple" to 0.0, "trail" to 0.0, "sparks" to 0.0, "edge" to 0.0, "bgLive" to 0.0, "fxColor" to "one", "sound" to "soft"),
        look("Rice paper", "Calm", "Ink on paper. Each tap leaves a drop.",
            *base("#F3EBDC", "#E4D6BC", "#C8442E", "#FFFBF2", "#E3D6BF", "#2B2118", "#5A4634", "#8A7560", "#B93A26", "#3A2A20", "#FFF7EA"),
            "bgKind" to "paper", "bgForce" to 0.7, "bgLive" to 0.0, "radius" to 0.12, "keyA" to 0.85, "actA" to 0.9, "line" to 0.15, "lineC" to "#CDBB9B", "font" to "serif", "press" to "sink", "glow" to 0.0, "ripple" to 0.25, "trail" to 0.0, "sparks" to 0.5, "spark" to "drops", "edge" to 0.0, "fxColor" to "one", "sound" to "paper"),
        look("Underline", "Calm", "A single line under each letter that lights as you go.",
            *base("#14161A", "#1B1E24", "#1B1E24", "#FFFFFF", "#FFFFFF", "#ECEFF4", "#A7AFBD", "#6E7686", "#66D9C2", "#8FA8FF", "#06201B"),
            "bgKind" to "solid", "shape" to "line", "keyA" to 0.18, "actA" to 0.1, "font" to "medium", "press" to "lift", "glow" to 0.3, "ripple" to 0.0, "trail" to 0.35, "sparks" to 0.0, "edge" to 0.0, "bgLive" to 0.0, "sound" to "soft"),
        look("Slate", "Calm", "Low contrast greys with one mint light.",
            *base("#1F252B", "#28313A", "#34424D", "#35414C", "#2A343D", "#EAF1F4", "#B4C3CC", "#8396A2", "#7CE0C3", "#7CC0E0", "#08221B"),
            "bgKind" to "fade", "keyA" to 0.9, "actA" to 0.9, "radius" to 0.4, "press" to "sink", "glow" to 0.35, "ripple" to 0.2, "trail" to 0.15, "sparks" to 0.0, "edge" to 0.0, "bgLive" to 0.2, "fxColor" to "one", "sound" to "wood"),
        look("Fog", "Calm", "Pale glass that never glares.",
            *base("#DDE4EA", "#F4F7FA", "#B9CAD9", "#FFFFFF", "#C9D5DF", "#1F2A33", "#435563", "#637786", "#2F6F92", "#7A6FB8", "#FFFFFF"),
            "bgKind" to "glow", "fill" to "glass", "keyA" to 0.62, "actA" to 0.6, "radius" to 0.45, "depth" to 0.4, "press" to "shrink", "glow" to 0.25, "ripple" to 0.35, "trail" to 0.0, "sparks" to 0.0, "edge" to 0.1, "bgLive" to 0.3, "sound" to "drop"),

        look("Deep sea", "Nature", "Bubbles rise from every key.",
            *base("#021521", "#04415A", "#0FA3B1", "#0B3A4D", "#072A39", "#E6FBFF", "#8FE3F2", "#6FA9B8", "#3FE0E8", "#6B9BFF", "#00191E"),
            "bgKind" to "bubbles", "bgForce" to 0.7, "bgLive" to 0.8, "shape" to "pill", "fill" to "fade", "keyA" to 0.7, "actA" to 0.7, "press" to "wobble", "glow" to 0.5, "ripple" to 0.7, "trail" to 0.0, "sparks" to 0.6, "spark" to "bubbles", "edge" to 0.3, "sound" to "bubble"),
        look("Blossom", "Nature", "Petals drift off as you type.",
            *base("#FBE9EE", "#F6C9D6", "#FFFFFF", "#FFFFFF", "#F3D3DC", "#4A2030", "#8A4A60", "#A87586", "#C2436E", "#8B6FC9", "#FFFFFF"),
            "bgKind" to "fade", "shape" to "leaf", "radius" to 0.7, "keyA" to 0.88, "actA" to 0.85, "font" to "medium", "press" to "tilt", "glow" to 0.2, "ripple" to 0.0, "trail" to 0.0, "sparks" to 0.8, "spark" to "petals", "edge" to 0.0, "bgLive" to 0.3, "sound" to "drop"),
        look("Forest", "Nature", "Layered hills at dusk.",
            *base("#0C1A14", "#1F4432", "#E8B65A", "#1E3529", "#14261D", "#F1F4E4", "#C5D9A8", "#8BA38C", "#E9BE6A", "#8FD694", "#1F1500"),
            "bgKind" to "hills", "bgForce" to 0.8, "bgLive" to 0.2, "radius" to 0.3, "keyA" to 0.82, "actA" to 0.82, "font" to "serif", "press" to "sink", "glow" to 0.45, "ripple" to 0.2, "trail" to 0.2, "sparks" to 0.35, "spark" to "embers", "edge" to 0.1, "sound" to "wood"),
        look("First snow", "Nature", "Cold light and slow flakes.",
            *base("#E8F0F8", "#FFFFFF", "#A9C7E6", "#FFFFFF", "#D2E1F0", "#16324F", "#3D648C", "#6B89A8", "#2C74B8", "#6FA8DC", "#FFFFFF"),
            "bgKind" to "dots", "bgForce" to 0.4, "bgLive" to 0.3, "radius" to 0.5, "keyA" to 0.9, "actA" to 0.9, "font" to "medium", "press" to "shrink", "glow" to 0.15, "ripple" to 0.2, "trail" to 0.0, "sparks" to 0.7, "spark" to "snow", "edge" to 0.0, "sound" to "marble"),
        look("Desert dusk", "Nature", "Dunes under a violet sky.",
            *base("#2A1530", "#8A3F4D", "#F2A65A", "#4A2744", "#381C38", "#FFF0DE", "#FFC999", "#C79AA0", "#FFB067", "#FF6F91", "#2B1000"),
            "bgKind" to "hills", "bgForce" to 1.0, "bgLive" to 0.2, "shape" to "arch", "keyA" to 0.72, "actA" to 0.72, "press" to "lift", "glow" to 0.5, "ripple" to 0.3, "trail" to 0.4, "sparks" to 0.0, "edge" to 0.3, "sound" to "soft"),
        look("Rain", "Nature", "Streaks on a dark window.",
            *base("#0E141B", "#1D2B3A", "#5E86A8", "#9FC2DC", "#6E92AD", "#EAF3FA", "#B3D0E4", "#7E99AE", "#8CC8F2", "#B7E3FF", "#04131E"),
            "bgKind" to "fade", "bgLive" to 0.4, "fill" to "glass", "keyA" to 0.13, "actA" to 0.1, "radius" to 0.3, "line" to 0.15, "lineC" to "#9FC2DC", "press" to "sink", "glow" to 0.3, "ripple" to 0.8, "trail" to 0.0, "sparks" to 0.5, "spark" to "streaks", "edge" to 0.2, "fxColor" to "one", "sound" to "drop"),

        look("Keycaps", "Retro", "Thick beige keycaps with a deep thock.",
            *base("#3B3A36", "#2C2B28", "#2C2B28", "#E8E2D0", "#A7A08C", "#2A2822", "#2A2822", "#6B6656", "#D8553B", "#E9A23B", "#FFF6EC"),
            "bgKind" to "solid", "fill" to "cap", "keyA" to 1.0, "actA" to 1.0, "radius" to 0.2, "depth" to 0.8, "gapX" to 0.05, "gapY" to 0.05, "font" to "medium", "case" to "upper", "size" to 0.4, "press" to "sink", "bubble" to false, "glow" to 0.0, "ripple" to 0.0, "trail" to 0.0, "sparks" to 0.0, "edge" to 0.0, "bgLive" to 0.0, "fadeMs" to 0.1, "sound" to "thock"),
        look("Typewriter", "Retro", "Black round keys with a bell-era rattle.",
            *base("#1A1714", "#2B2520", "#2B2520", "#0F0E0D", "#0F0E0D", "#F6EEDC", "#F6EEDC", "#B4A88F", "#C9A35B", "#C9A35B", "#1A1200"),
            "bgKind" to "carbon", "bgForce" to 0.3, "shape" to "circle", "fill" to "raised", "keyA" to 1.0, "actA" to 1.0, "line" to 0.55, "lineC" to "#C9BFA6", "depth" to 0.7, "gapX" to 0.07, "gapY" to 0.05, "font" to "serif", "case" to "upper", "press" to "sink", "bubble" to false, "letters" to 0.4, "glow" to 0.0, "ripple" to 0.0, "trail" to 0.0, "sparks" to 0.0, "edge" to 0.0, "bgLive" to 0.0, "sound" to "typewriter"),
        look("Pocket game", "Retro", "Four greens and square pixels.",
            *base("#8BAC0F", "#9BBC0F", "#306230", "#9BBC0F", "#6C8F12", "#0F380F", "#0F380F", "#2E5A20", "#0F380F", "#306230", "#C4DE3A"),
            "bgKind" to "dots", "bgForce" to 0.25, "shape" to "square", "keyA" to 1.0, "actA" to 1.0, "line" to 0.5, "lineC" to "#0F380F", "font" to "mono", "bold" to true, "case" to "upper", "size" to 0.42, "press" to "invert", "glow" to 0.0, "ripple" to 0.0, "trail" to 0.0, "sparks" to 0.8, "spark" to "squares", "edge" to 0.0, "bgLive" to 0.0, "fxColor" to "one", "sound" to "pixel"),
        look("Mainframe", "Retro", "Amber on brown glass.",
            *base("#160B00", "#2A1600", "#5A3000", "#201000", "#160A00", "#FFB000", "#FFB000", "#A86F00", "#FFB000", "#FF7A00", "#1A0D00"),
            "bgKind" to "lines", "bgForce" to 0.7, "bgLive" to 0.4, "fill" to "inset", "depth" to 0.6, "radius" to 0.12, "keyA" to 1.0, "actA" to 1.0, "font" to "mono", "textGlow" to 0.45, "press" to "flash", "glow" to 0.35, "ripple" to 0.0, "trail" to 0.0, "letters" to 0.3, "sparks" to 0.0, "edge" to 0.3, "fxColor" to "one", "sound" to "clack"),
        look("Arcade", "Retro", "Candy buttons in a dark cabinet.",
            *base("#150A2A", "#2A1257", "#FFD23F", "#CF2A52", "#3BCEAC", "#FFFFFF", "#082A22", "#FFDCE4", "#FFD23F", "#0EAD69", "#2A1A00"),
            "bgKind" to "stars", "bgForce" to 0.6, "bgLive" to 0.8, "shape" to "circle", "fill" to "raised", "keyA" to 1.0, "actA" to 1.0, "depth" to 0.9, "font" to "black", "case" to "upper", "size" to 0.4, "press" to "sink", "glow" to 0.4, "ripple" to 0.5, "trail" to 0.0, "sparks" to 0.6, "spark" to "stars", "fxColor" to "rainbow", "edge" to 0.6, "sound" to "pixel"),

        look("Bubblegum", "Playful", "Soft pink pills that wobble.",
            *base("#FFD9EC", "#FFB3DA", "#B8E0FF", "#FFFFFF", "#FF9CCF", "#5A1240", "#5A1240", "#B0608E", "#D6337C", "#4C9BEA", "#FFFFFF"),
            "bgKind" to "bubbles", "bgForce" to 0.5, "bgLive" to 0.6, "shape" to "pill", "keyA" to 0.94, "actA" to 0.9, "font" to "medium", "bold" to true, "press" to "wobble", "wave" to 0.6, "glow" to 0.2, "ripple" to 0.3, "trail" to 0.0, "sparks" to 0.6, "spark" to "bubbles", "edge" to 0.0, "sound" to "bubble"),
        look("Confetti", "Playful", "White keys, every color under them.",
            *base("#FAFAFC", "#F0F0F5", "#FFD166", "#FFFFFF", "#E7E8F0", "#1D1D2B", "#4B4B63", "#7D7D96", "#6246EA", "#EF476F", "#FFFFFF"),
            "bgKind" to "solid", "radius" to 0.32, "keyA" to 1.0, "actA" to 1.0, "line" to 0.12, "lineC" to "#D9DAE6", "font" to "medium", "press" to "grow", "glow" to 0.35, "ripple" to 0.4, "trail" to 0.2, "sparks" to 0.9, "spark" to "squares", "fxColor" to "rainbow", "edge" to 0.2, "bgLive" to 0.0, "sound" to "marble"),
        look("Chalkboard", "Playful", "Chalk letters and dust.",
            *base("#1F3A33", "#26483F", "#F4F1DE", "#F4F1DE", "#F4F1DE", "#F7F5E8", "#DDE6D5", "#9DB5A8", "#FFE08A", "#FF9AA2", "#26210A"),
            "bgKind" to "paper", "bgForce" to 0.5, "fill" to "outline", "keyA" to 0.1, "actA" to 0.1, "line" to 0.22, "lineC" to "#9FB8AC", "radius" to 0.3, "font" to "casual", "size" to 0.5, "press" to "wobble", "glow" to 0.0, "ripple" to 0.0, "trail" to 0.4, "letters" to 0.4, "sparks" to 0.5, "spark" to "snow", "edge" to 0.0, "bgLive" to 0.0, "sound" to "paper"),
        look("Toy blocks", "Playful", "Bright bricks that lift under your thumbs.",
            *base("#FFF3D6", "#FFE3A3", "#FFE3A3", "#1F6FC0", "#CC3A2D", "#FFFFFF", "#FFFFFF", "#D3E8FF", "#1E9E5A", "#F6B93B", "#FFFFFF"),
            "bgKind" to "dots", "bgForce" to 0.5, "shape" to "round", "radius" to 0.15, "fill" to "cap", "keyA" to 1.0, "actA" to 1.0, "depth" to 0.9, "font" to "black", "size" to 0.44, "press" to "lift", "glow" to 0.0, "ripple" to 0.0, "trail" to 0.0, "wave" to 0.4, "sparks" to 0.5, "spark" to "squares", "fxColor" to "rainbow", "edge" to 0.0, "bgLive" to 0.0, "sound" to "wood"),
        look("Gold leaf", "Elegant", "Thin gold lines on black.",
            *base("#0B0A08", "#1C1810", "#8A6A2A", "#14120D", "#0E0C09", "#F0DFB4", "#D9BD78", "#9A8450", "#E2C078", "#FFF1C9", "#1C1300"),
            "bgKind" to "rays", "bgForce" to 0.35, "bgLive" to 0.4, "radius" to 0.1, "fill" to "outline", "line" to 0.18, "lineC" to "#8A6F3A", "font" to "serif", "press" to "flash", "glow" to 0.5, "ripple" to 0.2, "trail" to 0.4, "sparks" to 0.3, "spark" to "dots", "fxColor" to "one", "edge" to 0.4, "sound" to "marble"),
        look("Velvet", "Elegant", "Plum keys with a soft shine.",
            *base("#1C0716", "#4B1239", "#C06C9A", "#3E1531", "#2B0C22", "#FCEAF3", "#EFB3D0", "#A9789A", "#F08DBB", "#B388FF", "#2A0418"),
            "bgKind" to "glow", "bgForce" to 0.8, "bgLive" to 0.4, "fill" to "fade", "radius" to 0.55, "keyA" to 0.85, "actA" to 0.85, "font" to "medium", "press" to "sink", "glow" to 0.7, "ripple" to 0.3, "trail" to 0.3, "sparks" to 0.0, "edge" to 0.3, "sound" to "soft"),
        look("Porcelain", "Elegant", "White and cobalt, pressed into place.",
            *base("#F5F6F4", "#E7EAEE", "#2446A8", "#F9FAF8", "#DDE3EE", "#17307C", "#2446A8", "#7083B3", "#2446A8", "#6F8FE8", "#FFFFFF"),
            "bgKind" to "solid", "fill" to "inset", "depth" to 0.5, "radius" to 0.35, "keyA" to 1.0, "actA" to 1.0, "font" to "serif", "press" to "flash", "glow" to 0.2, "ripple" to 0.4, "trail" to 0.0, "sparks" to 0.0, "fxColor" to "one", "edge" to 0.0, "bgLive" to 0.0, "sound" to "marble"),
        look("Carbon red", "Elegant", "Woven black with a racing line.",
            *base("#0D0E10", "#1B1D21", "#1B1D21", "#1A1C20", "#121316", "#F4F5F7", "#FF5A5F", "#83878F", "#FF3B41", "#FF8A5C", "#FFFFFF"),
            "bgKind" to "carbon", "bgForce" to 0.8, "shape" to "slant", "radius" to 0.12, "keyA" to 0.94, "actA" to 0.94, "line" to 0.12, "lineC" to "#3A3D44", "font" to "condensed", "bold" to true, "case" to "upper", "size" to 0.42, "press" to "tilt", "glow" to 0.6, "ripple" to 0.0, "trail" to 0.9, "sparks" to 0.3, "spark" to "streaks", "fxColor" to "speed", "edge" to 0.9, "bgLive" to 0.3, "sound" to "clack"),

        look("Big and clear", "Easy to read", "Large letters, strong contrast, no movement.",
            *base("#000000", "#000000", "#000000", "#1F1F1F", "#000000", "#FFFFFF", "#FFE100", "#FFE100", "#FFE100", "#FFE100", "#000000"),
            "bgKind" to "solid", "keyA" to 1.0, "actA" to 1.0, "line" to 0.4, "lineC" to "#FFFFFF", "radius" to 0.15, "bold" to true, "size" to 0.72, "hintSize" to 0.6, "press" to "invert", "glow" to 0.0, "ripple" to 0.0, "trail" to 0.0, "sparks" to 0.0, "edge" to 0.0, "bgLive" to 0.0, "sound" to "clack"),
        look("Big and bright", "Easy to read", "Large black letters on white.",
            *base("#FFFFFF", "#FFFFFF", "#FFFFFF", "#FFFFFF", "#E2E2E2", "#000000", "#000000", "#4A4A4A", "#0040C0", "#0040C0", "#FFFFFF"),
            "bgKind" to "solid", "keyA" to 1.0, "actA" to 1.0, "line" to 0.4, "lineC" to "#000000", "radius" to 0.15, "bold" to true, "size" to 0.72, "hintSize" to 0.6, "press" to "invert", "glow" to 0.0, "ripple" to 0.0, "trail" to 0.0, "sparks" to 0.0, "edge" to 0.0, "bgLive" to 0.0, "sound" to "clack"),
        look("Night reading", "Easy to read", "Dim red, for dark rooms.",
            *base("#070000", "#120202", "#120202", "#1A0505", "#100202", "#E0553F", "#C0483A", "#A8483C", "#E0553F", "#B03A2A", "#0A0000"),
            "bgKind" to "solid", "keyA" to 1.0, "actA" to 1.0, "radius" to 0.3, "size" to 0.5, "press" to "flash", "glow" to 0.2, "ripple" to 0.0, "trail" to 0.0, "sparks" to 0.0, "edge" to 0.0, "bgLive" to 0.0, "fxColor" to "one", "sound" to "soft"),
    )
    private val BY_ID = ALL.associateBy { it.id }
    val FAMILIES = ALL.map { it.family }.distinct()
    fun byId(id: String) = BY_ID[id]
    const val DEFAULT = "afterglow"

    /** A new look nobody has: colors that belong together, any shape and material, always readable. */
    fun surprise(seed: Long): Look {
        val r = Random(seed)
        fun <T> pick(l: List<T>) = l[r.nextInt(l.size)]
        fun opt(k: String, vararg not: String) = pick(Look.FIELD[k]!!.options.map { it.first }.filter { it !in not })
        fun u(a: Float, b: Float) = a + r.nextFloat() * (b - a)
        val dark = r.nextFloat() < 0.72f
        val h = r.nextFloat() * 360; val step = pick(listOf(28f, 150f, 180f, 120f, -40f)); val h2 = h + step
        val m = HashMap<String, Any>()
        m["bgKind"] = opt("bgKind", "photo"); m["bgForce"] = u(0.4f, 0.9f); m["bgLive"] = u(0.2f, 0.9f)
        m["bg1"] = if (dark) Colors.hsv(h, u(0.4f, 0.8f), u(0.05f, 0.12f)) else Colors.hsv(h, u(0.03f, 0.14f), u(0.92f, 0.99f))
        m["bg2"] = if (dark) Colors.hsv(h2, u(0.5f, 0.85f), u(0.2f, 0.36f)) else Colors.hsv(h2, u(0.08f, 0.22f), u(0.9f, 0.98f))
        m["bg3"] = Colors.hsv(h + step / 2, 0.7f, if (dark) 0.55f else 0.92f)
        m["shape"] = opt("shape"); m["radius"] = u(0.1f, 0.6f); m["fill"] = opt("fill"); m["depth"] = u(0.3f, 0.8f)
        val glass = m["fill"] == "glass" || m["fill"] == "outline"
        m["key"] = if (dark) Colors.hsv(h, u(0.3f, 0.6f), if (glass) 0.9f else u(0.16f, 0.26f)) else Colors.hsv(h, u(0f, 0.06f), 1f)
        m["act"] = if (dark) Colors.hsv(h, u(0.3f, 0.6f), if (glass) 0.7f else u(0.1f, 0.16f)) else Colors.hsv(h, u(0.08f, 0.18f), 0.9f)
        m["keyA"] = if (glass && dark) 0.13f else u(0.8f, 1f); m["actA"] = m["keyA"]!!
        m["line"] = pick(listOf(0f, 0f, 0.15f, 0.3f)); m["lineC"] = Colors.hsv(h2, 0.5f, if (dark) 0.75f else 0.6f)
        m["text"] = if (dark) Colors.hsv(h, 0.06f, 1f) else Colors.hsv(h, 0.6f, 0.16f)
        m["actText"] = if (dark) Colors.hsv(h2, 0.25f, 0.98f) else Colors.hsv(h2, 0.7f, 0.3f)
        m["hint"] = if (dark) Colors.hsv(h, 0.2f, 0.74f) else Colors.hsv(h, 0.4f, 0.4f)
        m["accent"] = if (dark) Colors.hsv(h2, 0.6f, 1f) else Colors.hsv(h2, 0.85f, 0.55f)
        m["accent2"] = Colors.hsv(h2 + pick(listOf(40f, -50f, 180f)), 0.6f, if (dark) 1f else 0.7f)
        m["onAccent"] = if (Colors.contrast(m["accent"] as Int, -1) > 4.5) -1 else 0xFF0A0A10.toInt()
        m["font"] = opt("font", "cursive", "thin", "caps"); m["press"] = opt("press"); m["sound"] = opt("sound"); m["spark"] = opt("spark"); m["fxColor"] = opt("fxColor")
        for (k in listOf("glow", "ripple", "trail", "sparks", "edge", "wave")) m[k] = if (r.nextFloat() < 0.55f) u(0.25f, 0.85f) else 0f
        m["letters"] = if (r.nextFloat() < 0.15f) 0.6f else 0f
        val a = listOf("Quiet", "Electric", "Velvet", "Lunar", "Solar", "Paper", "Midnight", "Crystal", "Copper", "Mint", "Static", "Distant", "Lucid", "Feral", "Slow", "Bright")
        val b = listOf("orchard", "signal", "harbor", "comet", "garden", "engine", "tide", "lantern", "mirage", "canyon", "echo", "meadow", "prism", "ember", "drift", "atlas")
        return Look("surprise-$seed", pick(a) + " " + pick(b), m, "Mine", "Made for you just now.")
    }

    /** Worst contrast between letters and what is really behind them, over all the colors the background can take. */
    fun readable(l: Look, text: String = "text", key: String = "key", alpha: String = "keyA"): Double {
        val bgs = if (l.s("bgKind") == "solid") listOf(l.c("bg1")) else {
            val f = l.f("bgForce"); listOf(l.c("bg1"), Colors.mix(l.c("bg1"), l.c("bg2"), 0.35f + 0.5f * f), Colors.mix(l.c("bg1"), l.c("bg3"), 0.3f * f))
        }
        val a = when (l.s("fill")) { "outline" -> l.f(alpha) * 0.35f; else -> if (l.s("shape") in setOf("line", "none")) 0f else l.f(alpha) }
        return bgs.minOf { Colors.contrast(l.c(text), Colors.over(l.c(key), it, a)) }
    }
}
