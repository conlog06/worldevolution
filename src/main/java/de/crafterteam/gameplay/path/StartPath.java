package de.crafterteam.gameplay.path;

/** Womit ein Profil startet – die jeweils andere Welt wird später freigeschaltet. */
public enum StartPath {
    SKYBLOCK("<aqua>☁ Skyblock"),
    CITY("<gold>🏙 Citybuild");

    public final String display;

    StartPath(String display) {
        this.display = display;
    }

    public static StartPath parse(String value) {
        if (value == null) return SKYBLOCK;
        return switch (value.trim().toUpperCase()) {
            case "CITY", "CITYBUILD" -> CITY;
            default -> SKYBLOCK;
        };
    }
}
