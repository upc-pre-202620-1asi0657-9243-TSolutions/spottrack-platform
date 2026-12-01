package com.spottrack.platform.shared.domain.model.valueobjects;

import java.util.Locale;

/**
 * Primary target muscle group (or cardio focus) of a piece of gym equipment,
 * used to filter and suggest alternative machines when a requested unit is busy.
 */
public enum MuscleGroup {
    CARDIO,
    CHEST,
    BACK,
    LEGS,
    SHOULDERS,
    ARMS,
    CORE,
    FULL_BODY;

    /**
     * Infers a sensible muscle group from the machine name when legacy records
     * or seeders do not explicitly specify one.
     */
    public static MuscleGroup inferFromEquipmentName(String equipmentName) {
        if (equipmentName == null || equipmentName.isBlank()) {
            return FULL_BODY;
        }
        String n = equipmentName.toLowerCase(Locale.ROOT);
        if (n.contains("treadmill") || n.contains("cinta") || n.contains("bike")
                || n.contains("bicicleta") || n.contains("elliptic") || n.contains("elíptic")
                || n.contains("eliptic") || n.contains("remo") || n.contains("row")
                || n.contains("escaladora") || n.contains("stair") || n.contains("cardio")) {
            return CARDIO;
        }
        if (n.contains("leg") || n.contains("pierna") || n.contains("squat")
                || n.contains("sentadilla") || n.contains("calf") || n.contains("pantorrilla")
                || n.contains("glúteo") || n.contains("gluteo") || n.contains("extensora")
                || n.contains("prensa")) {
            return LEGS;
        }
        if (n.contains("jalón") || n.contains("jalon") || n.contains("back")
                || n.contains("espalda") || n.contains("lat") || n.contains("dorsal")
                || n.contains("pull")) {
            return BACK;
        }
        if (n.contains("chest") || n.contains("pecho") || n.contains("pec")
                || n.contains("bench") || n.contains("banco press") || n.contains("polea")
                || n.contains("fly") || n.contains("press")) {
            return CHEST;
        }
        if (n.contains("shoulder") || n.contains("hombro") || n.contains("deltoid")
                || n.contains("militar")) {
            return SHOULDERS;
        }
        if (n.contains("bicep") || n.contains("bícep") || n.contains("tricep")
                || n.contains("trícep") || n.contains("arm") || n.contains("brazo")
                || n.contains("curl")) {
            return ARMS;
        }
        if (n.contains("core") || n.contains("abs") || n.contains("abdom")
                || n.contains("banco ajustable")) {
            return CORE;
        }
        return FULL_BODY;
    }
}
