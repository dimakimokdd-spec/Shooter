package ru.itschool.shooter;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public class GameServer {
    private final String serverName;
    private ServerSocket serverSocket;
    private DatagramSocket discoverySocket;
    private volatile boolean running = false;
    private final GameMap map = new GameMap();
    private final Map<Integer, Network.PlayerState> players = new ConcurrentHashMap<>();
    private final List<Network.PickupItem> pickups = new CopyOnWriteArrayList<>();
    private final Map<Integer, ObjectOutputStream> clientStreams = new ConcurrentHashMap<>();
    private final Map<Integer, Socket> clientSockets = new ConcurrentHashMap<>();
    private final AtomicInteger idGenerator = new AtomicInteger(1);
    private final AtomicInteger pickupIdGen = new AtomicInteger(1);
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(3);

    public GameServer(String serverName) {
        this.serverName = (serverName == null || serverName.trim().isEmpty())
            ? "Локальный сервер" : serverName.trim();
    }

    public void start() throws IOException {
        serverSocket = new ServerSocket();
        serverSocket.setReuseAddress(true);
        serverSocket.bind(new InetSocketAddress(Network.TCP_PORT));

        discoverySocket = new DatagramSocket();
        discoverySocket.setBroadcast(true);
        running = true;

        // Спавн по одному предмету каждые 10 секунд по всей карте (25% аптечка, 75% патроны)
        scheduler.scheduleAtFixedRate(() -> {
            if (!running) return;
            if (pickups.size() < 10) {
                int itemType = MathUtils.randomBoolean(0.25f) ? 1 : 2;
                spawnPickup(itemType);
            }
        }, 10, 10, TimeUnit.SECONDS);


        new Thread(() -> {
            while (running) {
                try {
                    Socket client = serverSocket.accept();
                    int clientId = idGenerator.getAndIncrement();
                    ObjectOutputStream out = new ObjectOutputStream(client.getOutputStream());
                    out.flush();
                    ObjectInputStream in = new ObjectInputStream(client.getInputStream());

                    clientSockets.put(clientId, client);
                    clientStreams.put(clientId, out);

                    synchronized (this) {
                        out.writeObject(clientId);
                        out.flush();
                    }

                    new Thread(() -> listenClient(clientId, client, in)).start();
                } catch (IOException ignored) {
                }
            }
        }).start();

        // Рассылка состояния мира 30 раз в секунду + проверка подбора предметов
        scheduler.scheduleAtFixedRate(() -> {
            if (!running) return;
            checkPickups();

            Network.WorldState state = new Network.WorldState();
            for (Map.Entry<Integer, Network.PlayerState> e : players.entrySet()) {
                Network.PlayerState copy = new Network.PlayerState();
                Network.PlayerState orig = e.getValue();
                copy.id = orig.id;
                copy.nickname = orig.nickname;
                copy.colorIndex = orig.colorIndex;
                copy.x = orig.x;
                copy.y = orig.y;
                copy.angle = orig.angle;
                copy.weaponType = orig.weaponType;
                copy.hp = orig.hp;
                copy.alive = orig.alive;
                copy.kills = orig.kills;
                copy.deaths = orig.deaths;
                state.players.put(e.getKey(), copy);
            }
            for (Network.PickupItem item : pickups) {
                Network.PickupItem pCopy = new Network.PickupItem();
                pCopy.id = item.id;
                pCopy.type = item.type;
                pCopy.x = item.x;
                pCopy.y = item.y;
                state.pickups.add(pCopy);
            }
            broadcast(state);
        }, 0, 33, TimeUnit.MILLISECONDS);

        // Периодический спавн каждые 10 секунд: 25% шанс аптечки, 75% шанс патронов
        scheduler.scheduleAtFixedRate(() -> {
            if (!running) return;
            if (pickups.size() < 8) {
                int itemType = MathUtils.randomBoolean(0.25f) ? 1 : 2;
                spawnPickup(itemType);
            }
        }, 10, 10, TimeUnit.SECONDS);

        // UDP-маячок раз в секунду для автопоиска серверов
        scheduler.scheduleAtFixedRate(() -> {
            if (!running || discoverySocket == null || discoverySocket.isClosed()) return;
            try {
                String payload = "SHOOTER_LAN|" + serverName + "|" + players.size();
                byte[] data = payload.getBytes(StandardCharsets.UTF_8);
                DatagramPacket packet = new DatagramPacket(
                    data, data.length,
                    InetAddress.getByName("255.255.255.255"),
                    Network.DISCOVERY_PORT
                );
                discoverySocket.send(packet);
            } catch (Exception ignored) {
            }
        }, 0, 1, TimeUnit.SECONDS);
    }

    private void spawnPickup(int type) {
        Vector2 bestPos = map.getRandomSpawnPoint();
        for (int attempt = 0; attempt < 30; attempt++) {
            Vector2 candidate = map.getRandomSpawnPoint();
            boolean tooClose = false;
            for (Network.PickupItem existing : pickups) {
                if (Vector2.dst(candidate.x, candidate.y, existing.x, existing.y) < 90f) {
                    tooClose = true;
                    break;
                }
            }
            if (!tooClose) {
                bestPos = candidate;
                break;
            }
        }

        Network.PickupItem item = new Network.PickupItem();
        item.id = pickupIdGen.getAndIncrement();
        item.type = type;
        item.x = bestPos.x;
        item.y = bestPos.y;
        pickups.add(item);
    }

    private void checkPickups() {
        for (Network.PlayerState p : players.values()) {
            if (!p.alive) continue;
            for (Network.PickupItem item : pickups) {
                if (Vector2.dst(p.x, p.y, item.x, item.y) <= GameMap.PLAYER_RADIUS + 14f) {
                    if (item.type == 1 && p.hp < 100) {
                        p.hp = Math.min(100, p.hp + 50);
                        pickups.remove(item);
                        break;
                    } else if (item.type == 2) {
                        pickups.remove(item);
                        Network.AmmoPickupEvent ev = new Network.AmmoPickupEvent();
                        ev.playerId = p.id;
                        ev.ammoAdded = 12;
                        broadcast(ev);
                        break;
                    }
                }
            }
        }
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

                    int finalColor = req.colorIndex;
                    boolean taken = false;
                    for (Network.PlayerState existing : players.values()) {
                        if (existing.colorIndex == finalColor) {
                            taken = true;
                            break;
                        }
                    }
                    if (taken) {
                        for (int c = 0; c < 15; c++) {
                            boolean cTaken = false;
                            for (Network.PlayerState existing : players.values()) {
                                if (existing.colorIndex == c) {
                                    cTaken = true;
                                    break;
                                }
                            }
                            if (!cTaken) {
                                finalColor = c;
                                break;
                            }
                        }
                    }
                    ps.colorIndex = finalColor;

                    Vector2 spawn = map.getRandomSpawnPoint();
                    ps.x = spawn.x;
                    ps.y = spawn.y;
                    ps.weaponType = 1;
                    ps.hp = 100;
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
            clientSockets.remove(clientId);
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
                int id = entry.getKey();
                clientStreams.remove(id);
                players.remove(id);
                Socket s = clientSockets.remove(id);
                if (s != null) {
                    try { s.close(); } catch (IOException ignored) {}
                }
            }
        }
    }
    private void handleShoot(int shooterId, Network.ShootRequest req) {
        Network.PlayerState shooter = players.get(shooterId);
        if (shooter == null || !shooter.alive) return;
        float angle = MathUtils.atan2(req.targetY - shooter.y, req.targetX - shooter.x);
        if (req.weaponType == 2) {
            float axeRange = 58f;
            float halfArcRad = 55f * MathUtils.degreesToRadians;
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
                        GameMap.RayResult wallCheck = map.castRay(shooterPos, angleToVictim, dist, null, shooterId);
                        if (wallCheck.hitPoint.dst(shooterPos) >= dist - GameMap.PLAYER_RADIUS) {
                            damagePlayer(shooter, victim, 100, 2);
                        }
                    }
                }
            }
        } else {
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
                    damagePlayer(shooter, victim, 50, 1);
                }
            }
        }
    }
    private void damagePlayer(Network.PlayerState attacker, Network.PlayerState victim, int damage, int killPoints) {
        victim.hp -= damage;
        if (victim.hp <= 0) {
            victim.hp = 0;
            victim.alive = false;
            victim.deaths++;
            attacker.kills += killPoints;
            Network.DeathEvent event = new Network.DeathEvent();
            event.victimId = victim.id;
            event.killerId = attacker.id;
            event.victimX = victim.x;
            event.victimY = victim.y;
            event.killerX = attacker.x;
            event.killerY = attacker.y;
            broadcast(event);
            scheduler.schedule(() -> {
                Network.PlayerState v = players.get(victim.id);
                if (v != null) {
                    Vector2 spawn = map.getRandomSpawnPoint();
                    v.x = spawn.x;
                    v.y = spawn.y;
                    v.hp = 100;
                    v.alive = true;
                }
            }, 3, TimeUnit.SECONDS);
        }
    }
    public void stop() {
        running = false;
        scheduler.shutdownNow();
        if (discoverySocket != null && !discoverySocket.isClosed()) {
            discoverySocket.close();
        }
        for (Socket s : clientSockets.values()) {
            try { s.close(); } catch (IOException ignored) {}
        }
        clientSockets.clear();
        clientStreams.clear();
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (IOException ignored) {}
    }
}
