package ru.itschool.shooter;

import java.io.Serializable;
import java.util.HashMap;

public class Network {
    public static final int TCP_PORT = 54555;

    public static class JoinRequest implements Serializable {
        public String nickname;
    }

    public static class PlayerState implements Serializable {
        public int id;
        public String nickname;
        public float x, y;
        public float angle;
        public int weaponType = 1; // 1 - винтовка, 2 - топор
        public boolean alive;
        public int kills;
        public int deaths;
    }

    public static class WorldState implements Serializable {
        public HashMap<Integer, PlayerState> players = new HashMap<>();
    }

    public static class ShootRequest implements Serializable {
        public float targetX, targetY;
        public int weaponType; // 1 - винтовка, 2 - топор
    }

    public static class ShootEvent implements Serializable {
        public int shooterId;
        public int weaponType;
        public float startX, startY;
        public float endX, endY;
        public float angle;
    }

    public static class DeathEvent implements Serializable {
        public int victimId;
        public int killerId;
        public float victimX, victimY;
        public float killerX, killerY;
    }
}
