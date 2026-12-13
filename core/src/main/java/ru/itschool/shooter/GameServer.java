package ru.itschool.shooter;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;

import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public class GameServer {
    private ServerSocket serverSocket;
    private volatile boolean running = false;
    private final GameMap map = new GameMap();
    private final Map<Integer, Network.PlayerState> players = new ConcurrentHashMap<>();
    private final Map<Integer, ObjectOutputStream> clientStreams = new ConcurrentHashMap<>();
    private final AtomicInteger idGenerator = new AtomicInteger(1);
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);

    public void start() throws IOException {
        serverSocket = new ServerSocket(Network.TCP_PORT);
        running = true;

        new Thread(() -> {
            while (running) {
                try {
                    Socket client = serverSocket.accept();
                    int clientId = idGenerator.getAndIncrement();
                    ObjectOutputStream out = new ObjectOutputStream(client.getOutputStream());
                    out.flush();
                    ObjectInputStream in = new ObjectInputStream(client.getInputStream());

                    clientStreams.put(clientId, out);
                    out.writeObject(clientId);
                    out.flush();

                    new Thread(() -> listenClient(clientId, client, in)).start();
                } catch (IOException ignored) {
                }
            }
        }).start();

        scheduler.scheduleAtFixedRate(() -> {
            Network.WorldState state = new Network.WorldState();
            for (Map.Entry<Integer, Network.PlayerState> e : players.entrySet()) {
                Network.PlayerState copy = new Network.PlayerState();
                Network.PlayerState orig = e.getValue();
                copy.id = orig.id;
                copy.nickname = orig.nickname;
                copy.x = orig.x;
                copy.y = orig.y;
                copy.angle = orig.angle;
                copy.weaponType = orig.weaponType;
                copy.alive = orig.alive;
                copy.kills = orig.kills;
                copy.deaths = orig.deaths;
                state.players.put(e.getKey(), copy);
            }
            broadcast(state);
        }, 0, 33, TimeUnit.MILLISECONDS);
    }

    private void listenClient(int clientId, Socket socket, ObjectInputStream in) {
        try {
            while (running && !socket.isClosed()) {
                Object obj = in.readObject();
                if (obj instanceof Network.JoinRequest) {
                    Network.JoinRequest req = (Network.JoinRequest) obj;
                    Network.PlayerState ps = new Network.PlayerState();
                    ps.id = clientId;
                    ps.nickname = (req.nickname == null || req.nickname.trim().isEmpty())
                        ? "Player_" + clientId : req.nickname.trim();
                    Vector2 spawn = map.getRandomSpawnPoint();
                    ps.x = spawn.x;
                    ps.y = spawn.y;
                    ps.weaponType = 1;
                    ps.alive = true;
                    players.put(clientId, ps);

                } else if (obj instanceof Network.PlayerState) {
                    Network.PlayerState incoming = (Network.PlayerState) obj;
                    Network.PlayerState current = players.get(clientId);
                    if (current != null && current.alive) {
                        if (!map.collidesWithWall(incoming.x, incoming.y, GameMap.PLAYER_RADIUS)) {
                            current.x = incoming.x;
                            current.y = incoming.y;
                        }
                        current.angle = incoming.angle;
                        current.weaponType = (incoming.weaponType == 2) ? 2 : 1;
                    }

                } else if (obj instanceof Network.ShootRequest) {
                    handleShoot(clientId, (Network.ShootRequest) obj);
                }
            }
        } catch (Exception ignored) {
        } finally {
            players.remove(clientId);
            clientStreams.remove(clientId);
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    private synchronized void broadcast(Object obj) {
        for (Map.Entry<Integer, ObjectOutputStream> entry : clientStreams.entrySet()) {
            try {
                ObjectOutputStream out = entry.getValue();
                out.reset();
                out.writeObject(obj);
                out.flush();
            } catch (IOException e) {
                clientStreams.remove(entry.getKey());
                players.remove(entry.getKey());
            }
        }
    }

    private void handleShoot(int shooterId, Network.ShootRequest req) {
        Network.PlayerState shooter = players.get(shooterId);
        if (shooter == null || !shooter.alive) return;

        float angle = MathUtils.atan2(req.targetY - shooter.y, req.targetX - shooter.x);

        if (req.weaponType == 2) {
            // АТАКА ТОПОРОМ (ближний бой по сектору, +2 очка за убийство)
            float axeRange = 58f;
            float halfArcRad = 55f * MathUtils.degreesToRadians; // Широкий взмах 110 градусов

            Network.ShootEvent swingEvent = new Network.ShootEvent();
            swingEvent.shooterId = shooterId;
            swingEvent.weaponType = 2;
            swingEvent.startX = shooter.x;
            swingEvent.startY = shooter.y;
            swingEvent.angle = angle;
            broadcast(swingEvent);

            Vector2 shooterPos = new Vector2(shooter.x, shooter.y);
            for (Network.PlayerState victim : players.values()) {
                if (!victim.alive || victim.id == shooterId) continue;

                Vector2 victimPos = new Vector2(victim.x, victim.y);
                float dist = shooterPos.dst(victimPos);
                if (dist <= axeRange + GameMap.PLAYER_RADIUS) {
                    float angleToVictim = MathUtils.atan2(victim.y - shooter.y, victim.x - shooter.x);
                    float angleDiff = Math.abs(MathUtils.atan2(
                        MathUtils.sin(angleToVictim - angle),
                        MathUtils.cos(angleToVictim - angle)
                    ));

                    if (angleDiff <= halfArcRad) {
                        // Проверяем, что между игроками нет стены
                        GameMap.RayResult wallCheck = map.castRay(shooterPos, angleToVictim, dist, null, shooterId);
                        if (wallCheck.hitPoint.dst(shooterPos) >= dist - GameMap.PLAYER_RADIUS) {
                            killPlayer(shooter, victim, 2);
                        }
                    }
                }
            }
        } else {
            // ВЫСТРЕЛ ИЗ ВИНТОВКИ (+1 очко за убийство)
            GameMap.RayResult res = map.castRay(new Vector2(shooter.x, shooter.y), angle, 1500f, players.values(), shooterId);

            Network.ShootEvent shootEvent = new Network.ShootEvent();
            shootEvent.shooterId = shooterId;
            shootEvent.weaponType = 1;
            shootEvent.startX = shooter.x;
            shootEvent.startY = shooter.y;
            shootEvent.endX = res.hitPoint.x;
            shootEvent.endY = res.hitPoint.y;
            shootEvent.angle = angle;
            broadcast(shootEvent);

            if (res.hitPlayerId != -1) {
                Network.PlayerState victim = players.get(res.hitPlayerId);
                if (victim != null && victim.alive) {
                    killPlayer(shooter, victim, 1);
                }
            }
        }
    }

    private void killPlayer(Network.PlayerState killer, Network.PlayerState victim, int points) {
        victim.alive = false;
        victim.deaths++;
        killer.kills += points;

        Network.DeathEvent event = new Network.DeathEvent();
        event.victimId = victim.id;
        event.killerId = killer.id;
        event.victimX = victim.x;
        event.victimY = victim.y;
        event.killerX = killer.x;
        event.killerY = killer.y;
        broadcast(event);

        scheduler.schedule(() -> {
            Network.PlayerState v = players.get(victim.id);
            if (v != null) {
                Vector2 spawn = map.getRandomSpawnPoint();
                v.x = spawn.x;
                v.y = spawn.y;
                v.alive = true;
            }
        }, 3, TimeUnit.SECONDS);
    }

    public void stop() {
        running = false;
        scheduler.shutdownNow();
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (IOException ignored) {}
    }
}
