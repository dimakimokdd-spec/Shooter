package ru.itschool.shooter;

import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;

public class GameMap {
    public static final float MAP_WIDTH = 1200f;
    public static final float MAP_HEIGHT = 680f;
    public static final float PLAYER_RADIUS = 14f;

    public final Array<Rectangle> walls = new Array<>();

    public GameMap() {
        // Внешний периметр лабиринта
        walls.add(new Rectangle(0, 0, MAP_WIDTH, 16));
        walls.add(new Rectangle(0, MAP_HEIGHT - 16, MAP_WIDTH, 16));
        walls.add(new Rectangle(0, 0, 16, MAP_HEIGHT));
        walls.add(new Rectangle(MAP_WIDTH - 16, 0, 16, MAP_HEIGHT));

        // Левый сектор лабиринта
        walls.add(new Rectangle(110, 90, 20, 180));
        walls.add(new Rectangle(110, 350, 20, 240));
        walls.add(new Rectangle(110, 90, 140, 20));
        walls.add(new Rectangle(210, 190, 20, 210));
        walls.add(new Rectangle(110, 480, 180, 20));
        walls.add(new Rectangle(270, 300, 130, 20));
        walls.add(new Rectangle(310, 90, 20, 130));
        walls.add(new Rectangle(380, 400, 20, 190));

        // Центральный узел (перекрёстки и колонны)
        walls.add(new Rectangle(460, 150, 120, 20));
        walls.add(new Rectangle(460, 250, 20, 180));
        walls.add(new Rectangle(560, 310, 80, 60)); // Центральный блок
        walls.add(new Rectangle(470, 510, 260, 20));
        walls.add(new Rectangle(590, 80, 20, 150));
        walls.add(new Rectangle(720, 250, 20, 180));
        walls.add(new Rectangle(620, 150, 120, 20));

        // Правый сектор лабиринта
        walls.add(new Rectangle(800, 400, 20, 190));
        walls.add(new Rectangle(870, 90, 20, 130));
        walls.add(new Rectangle(800, 300, 130, 20));
        walls.add(new Rectangle(910, 480, 180, 20));
        walls.add(new Rectangle(970, 190, 20, 210));
        walls.add(new Rectangle(950, 90, 140, 20));
        walls.add(new Rectangle(1070, 90, 20, 180));
        walls.add(new Rectangle(1070, 350, 20, 240));
    }

    public boolean collidesWithWall(float x, float y, float radius) {
        Rectangle playerBox = new Rectangle(x - radius, y - radius, radius * 2, radius * 2);
        for (Rectangle wall : walls) {
            if (wall.overlaps(playerBox)) return true;
        }
        return false;
    }

    public Vector2 getRandomSpawnPoint() {
        for (int i = 0; i < 200; i++) {
            float rx = MathUtils.random(40f, MAP_WIDTH - 40f);
            float ry = MathUtils.random(40f, MAP_HEIGHT - 40f);
            if (!collidesWithWall(rx, ry, PLAYER_RADIUS + 6f)) {
                return new Vector2(rx, ry);
            }
        }
        return new Vector2(60, 60);
    }

    public static class RayResult {
        public Vector2 hitPoint;
        public int hitPlayerId = -1;

        public RayResult(Vector2 hitPoint, int hitPlayerId) {
            this.hitPoint = hitPoint;
            this.hitPlayerId = hitPlayerId;
        }
    }

    public RayResult castRay(Vector2 start, float angleRad, float maxDist, Iterable<Network.PlayerState> players, int ignorePlayerId) {
        Vector2 end = new Vector2(
            start.x + MathUtils.cos(angleRad) * maxDist,
            start.y + MathUtils.sin(angleRad) * maxDist
        );

        float closestDist = maxDist;
        Vector2 closestPoint = new Vector2(end);
        int hitPlayer = -1;

        // 1. Проверка пересечения со стенами
        Vector2 intersection = new Vector2();
        for (Rectangle w : walls) {
            Vector2[] corners = {
                new Vector2(w.x, w.y),
                new Vector2(w.x + w.width, w.y),
                new Vector2(w.x + w.width, w.y + w.height),
                new Vector2(w.x, w.y + w.height)
            };
            for (int i = 0; i < 4; i++) {
                Vector2 p1 = corners[i];
                Vector2 p2 = corners[(i + 1) % 4];
                if (Intersector.intersectSegments(start, end, p1, p2, intersection)) {
                    float d = start.dst(intersection);
                    if (d < closestDist) {
                        closestDist = d;
                        closestPoint.set(intersection);
                    }
                }
            }
        }

        // 2. Проверка пересечения с другими живыми игроками
        if (players != null) {
            for (Network.PlayerState p : players) {
                if (!p.alive || p.id == ignorePlayerId) continue;
                Vector2 center = new Vector2(p.x, p.y);
                float distToLine = Intersector.distanceSegmentPoint(start, closestPoint, center);
                if (distToLine <= PLAYER_RADIUS) {
                    float proj = new Vector2(center).sub(start).dot(new Vector2(closestPoint).sub(start).nor());
                    float offset = (float) Math.sqrt(Math.max(0, PLAYER_RADIUS * PLAYER_RADIUS - distToLine * distToLine));
                    float hitDist = proj - offset;
                    if (hitDist >= 0 && hitDist < closestDist) {
                        closestDist = hitDist;
                        closestPoint.set(start).add(
                            MathUtils.cos(angleRad) * hitDist,
                            MathUtils.sin(angleRad) * hitDist
                        );
                        hitPlayer = p.id;
                    }
                }
            }
        }

        return new RayResult(closestPoint, hitPlayer);
    }
}
