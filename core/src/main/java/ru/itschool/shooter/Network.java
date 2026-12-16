package ru.itschool.shooter;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class Network {
    public static final int TCP_PORT = 54555;
    public static final int DISCOVERY_PORT = 54556;

    public static class JoinRequest implements Serializable {
        public String nickname;
        public int colorIndex; // 0: Синий, 1: Зелёный, 2: Жёлтый, 3: Фиолетовый, 4: Бирюзовый
    }

    public static class PlayerState implements Serializable {
        public int id;
        public String nickname;
        public int colorIndex;
        public float x, y;
        public float angle;
        public int weaponType = 1; // 1 - винтовка, 2 - топор
        public int hp = 100;
        public boolean alive;
        public int kills;
        public int deaths;
    }

    public static class PickupItem implements Serializable {
        public int id;
        public int type; // 1 - аптечка (+50 HP), 2 - коробка патронов (+12 патронов)
        public float x, y;
    }

    public static class WorldState implements Serializable {
        public HashMap<Integer, PlayerState> players = new HashMap<>();
        public List<PickupItem> pickups = new ArrayList<>();
    }

    public static class ShootRequest implements Serializable {
        public float targetX, targetY;
        public int weaponType;
    }

    public static class ShootEvent implements Serializable {
        public int shooterId;
        public int weaponType;
        public float startX, startY;
        public float endX, endY;
        public float angle;
    }

    public static class AmmoPickupEvent implements Serializable {
        public int playerId;
        public int ammoAdded;
    }

    public static class DeathEvent implements Serializable {
        public int victimId;
        public int killerId;
        public float victimX, victimY;
        public float killerX, killerY;
    }
}
