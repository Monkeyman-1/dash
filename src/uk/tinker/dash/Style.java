package uk.tinker.dash;

/** The looks to choose from. Every one keeps things to read or press far lighter or darker than what is behind them. */
final class Style {
    static final int ARC = 0, NEEDLE = 1, BLOCKS = 2, DOTS = 3;
    /** What the cards and backdrop are made of. */
    static final int FLAT = 0, BUBBLE = 1, JELLY = 2, ICE = 3, GLASS = 4, ARCADE = 5;
    static final Style[] ALL = {
        new Style("Sunny", "sunny", ARC, 18, 0xFF000000, 0xFFFFF4E0, 0xFF140D06, 0xFFFF9500, 0xFF140D06, 0xFFFFD9A0),
        new Style("Classic", "classic", NEEDLE, 10, 0xFF000000, 0xFFF4F4F4, 0xFF101010, 0xFFD9101E, 0xFFFFFFFF, 0xFFFFC9A8)
                .dial(0xFFF4F4F4, 0xFF101010, 0xFFB8B8B8, 0xFF101010, 0xFFFFFFFF),
        new Style("Rally", "rally", BLOCKS, 3, 0xFF000000, 0xFFFFFFFF, 0xFF000000, 0xFFFFE100, 0xFF000000, 0xFFFFE88A),
        new Style("British", "british", NEEDLE, 14, 0xFF0A3A21, 0xFFF8EED6, 0xFF0B2415, 0xFFF0B92E, 0xFF0B2415, 0xFFF5DFA8)
                .dial(0xFF0A0A0A, 0xFFF8EED6, 0xFFF0B92E, 0xFFF8EED6, 0xFF0B2415),
        new Style("Disco", "disco", DOTS, 30, 0xFF000000, 0xFFFFFFFF, 0xFF22000F, 0xFFFF3D94, 0xFF22000F, 0xFFFFC2DC),
        // Dark on light, which is easiest to see in full sun.
        new Style("Daylight", "classic", ARC, 12, 0xFFFAFAFA, 0xFF101010, 0xFFFFFFFF, 0xFFFF5A1F, 0xFF101010, 0xFFFFCDB0),
        new Style("Bubbles", "bubble", ARC, 34, 0xFF1E0826, 0xFFFFFFFF, 0xFF2A0A30, 0xFFFF7A10, 0xFF2A0A00, 0xFFFFD0A0).of(BUBBLE, 0xFFF7EEFA),
        new Style("Jelly 2001", "bubble", ARC, 22, 0xFFDDE2DC, 0xFF142010, 0xFF142010, 0xFFFF8A1E, 0xFF241000, 0xFFD6F0A8).of(JELLY, 0xFFF4F6F3),
        new Style("Frosted ice", "ice", ARC, 22, 0xFFD0DCDC, 0xFF0A1C20, 0xFF0A1C20, 0xFF10343A, 0xFFFFFFFF, 0xFFD8ECEC).of(ICE, 0xE6F5FAFA),
        new Style("Liquid glass", "ice", ARC, 26, 0xFF7A1A60, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF8A1050, 0xFFFFC9DC).of(GLASS, 0x99300830),
        new Style("Arcade", "arcade", BLOCKS, 0, 0xFF0B0418, 0xFFFFFFFF, 0xFF0B0418, 0xFFFFE100, 0xFF0B0418, 0xFFFFE88A).of(ARCADE, 0xFFFFFFFF),
    };

    final String name, font;
    final int kind, corner, back, card, ink, accent, onAccent, dim;
    int skin, fill;
    /** Only for dials with a needle: the face, its marks, its rim, and the middle with its number. */
    int face, marks, rim, hub, hubInk;

    /** dim is the colour of writing at night. */
    private Style(String name, String font, int kind, int corner, int back, int card, int ink, int accent, int onAccent, int dim) {
        this.name = name;
        this.font = font;
        this.kind = kind;
        this.corner = corner;
        this.back = back;
        this.card = card;
        this.ink = ink;
        this.accent = accent;
        this.onAccent = onAccent;
        this.dim = dim;
    }

    /** fill is the colour of the cards, where that differs from the writing on the backdrop. */
    private Style of(int skin, int fill) {
        this.skin = skin;
        this.fill = fill;
        return this;
    }

    private Style dial(int face, int marks, int rim, int hub, int hubInk) {
        this.face = face;
        this.marks = marks;
        this.rim = rim;
        this.hub = hub;
        this.hubInk = hubInk;
        return this;
    }

    /** A colour that shows up on Android's dark question boxes. */
    int onDark() { return (accent >> 8 & 255) < 80 && (accent >> 16 & 255) < 80 ? dim : accent; }

    /** a with some of b mixed in, from 0 to 1. */
    static int mix(int a, int b, float part) {
        int out = 0xFF;
        for (int s = 16; s >= 0; s -= 8) {
            int x = a >> s & 255, y = b >> s & 255;
            out = out << 8 | Math.round(x + (y - x) * part);
        }
        return out;
    }
}
