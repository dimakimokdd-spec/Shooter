package ru.itschool.shooter;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.*;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.viewport.FitViewport;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.badlogic.gdx.utils.viewport.Viewport;

import java.io.*;
import java.net.Socket;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class GameScreen extends ScreenAdapter {
    private final ShooterGame game;
    private Socket socket;
    private ObjectOutputStream out;
    private ObjectInputStream in;

    private final GameMap map = new GameMap();
    private final ShapeRenderer shapeRenderer = new ShapeRenderer();
    private final OrthographicCamera camera = new OrthographicCamera();
    private final Viewport viewport;

    private final Map<Integer, Network.PlayerState> players = new ConcurrentHashMap<>();
    private final Array<DeathMarker> deathMarkers = new Array<>();
    private final Array<BulletTracer> tracers = new Array<>();
    private final Array<AxeSwing> axeSwings = new Array<>();

    private int myId = -1;
    private boolean joined = false;
    private final float moveSpeed = 225f;
    private float attackCooldown = 0f;
    private int selectedWeapon = 1; // 1 - винтовка, 2 - топор

    private Vector2 killerPosForMe = null;
    private Vector2 myDeathPos = null;

    private final Stage uiStage;
    private final Stage mobileHudStage;
    private final Skin skin;

    // Элементы сенсорного управления для телефона
    private Touchpad moveTouchpad;
    private Touchpad aimTouchpad;
    private TextButton weapon1Btn;
    private TextButton weapon2Btn;
    private boolean mobileTabPressed = false;

    private static class DeathMarker {
        float x, y, timer;
        DeathMarker(float x, float y) {
            this.x = x;
            this.y = y;
            this.timer = 1.0f;
        }
    }

    private static class BulletTracer {
        float startX, startY, endX, endY, timer;
        final float maxTime = 0.14f;

        BulletTracer(float startX, float startY, float endX, float endY) {
            this.startX = startX;
            this.startY = startY;
            this.endX = endX;
            this.endY = endY;
            this.timer = maxTime;
        }
    }

    private static class AxeSwing {
        float x, y, angle, timer;
        final float maxTime = 0.18f;

        AxeSwing(float x, float y, float angle) {
            this.x = x;
            this.y = y;
            this.angle = angle;
            this.timer = maxTime;
        }
    }

    public GameScreen(ShooterGame game, String serverIp, Skin skin) throws IOException {
        this.game = game;
        this.skin = skin;
        this.uiStage = new Stage(new ScreenViewport());
        this.mobileHudStage = new Stage(new ScreenViewport());

        viewport = new FitViewport(GameMap.MAP_WIDTH, GameMap.MAP_HEIGHT, camera);
        viewport.update(Gdx.graphics.getWidth(), Gdx.graphics.getHeight(), true);
        camera.position.set(GameMap.MAP_WIDTH / 2f, GameMap.MAP_HEIGHT / 2f, 0);
        camera.update();

        socket = new Socket(serverIp, Network.TCP_PORT);
        out = new ObjectOutputStream(socket.getOutputStream());
        out.flush();
        in = new ObjectInputStream(socket.getInputStream());

        new Thread(this::listenServer).start();
        setupMobileControls();
        setupNicknamePrompt();
    }

    private void listenServer() {
        try {
            Object first = in.readObject();
            if (first instanceof Integer) {
                myId = (Integer) first;
            }
            while (!socket.isClosed()) {
                Object obj = in.readObject();
                if (obj instanceof Network.WorldState) {
                    Network.WorldState ws = (Network.WorldState) obj;
                    players.clear();
                    players.putAll(ws.players);

                    Network.PlayerState me = players.get(myId);
                    if (me != null && me.alive) {
                        killerPosForMe = null;
                        myDeathPos = null;
                    }
                } else if (obj instanceof Network.ShootEvent) {
                    Network.ShootEvent se = (Network.ShootEvent) obj;
                    if (se.shooterId != myId) {
                        Gdx.app.postRunnable(() -> {
                            if (se.weaponType == 2) {
                                axeSwings.add(new AxeSwing(se.startX, se.startY, se.angle));
                            } else {
                                tracers.add(new BulletTracer(se.startX, se.startY, se.endX, se.endY));
                            }
                        });
                    }
                } else if (obj instanceof Network.DeathEvent) {
                    Network.DeathEvent ev = (Network.DeathEvent) obj;
                    Gdx.app.postRunnable(() -> {
                        deathMarkers.add(new DeathMarker(ev.victimX, ev.victimY));
                        if (ev.victimId == myId) {
                            killerPosForMe = new Vector2(ev.killerX, ev.killerY);
                            myDeathPos = new Vector2(ev.victimX, ev.victimY);
                        }
                    });
                }
            }
        } catch (Exception ignored) {
        }
    }

    private synchronized void sendToServer(Object obj) {
        try {
            if (out != null && !socket.isClosed()) {
                out.reset();
                out.writeObject(obj);
                out.flush();
            }
        } catch (IOException ignored) {
        }
    }

    private void setupNicknamePrompt() {
        Gdx.input.setInputProcessor(uiStage);
        Table table = new Table();
        table.setFillParent(true);

        Label label = new Label("Введите ваш никнейм перед входом на карту:", skin);
        TextField nickField = new TextField("", skin);
        TextButton playBtn = new TextButton("Войти в игру", skin);

        playBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                String nick = nickField.getText().trim();
                if (!nick.isEmpty()) {
                    Network.JoinRequest req = new Network.JoinRequest();
                    req.nickname = nick;
                    sendToServer(req);
                    joined = true;
                    Gdx.input.setInputProcessor(game.mobileControls ? mobileHudStage : null);
                }
            }
        });

        table.add(label).padBottom(15).row();
        table.add(nickField).width(280).height(45).padBottom(15).row();
        table.add(playBtn).width(200).height(45);
        uiStage.addActor(table);
    }

    private void setupMobileControls() {
        Table hudTable = new Table();
        hudTable.setFillParent(true);

        // Верхняя панель: Счёт (TAB) и кнопки выбора оружия
        TextButton tabBtn = new TextButton("Счёт", skin);
        tabBtn.addListener(new InputListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                mobileTabPressed = true;
                return true;
            }
            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                mobileTabPressed = false;
            }
        });

        weapon1Btn = new TextButton("[1: Винтовка]", skin);
        weapon2Btn = new TextButton("2: Топор", skin);

        weapon1Btn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                selectedWeapon = 1;
                weapon1Btn.setText("[1: Винтовка]");
                weapon2Btn.setText("2: Топор");
            }
        });

        weapon2Btn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                selectedWeapon = 2;
                weapon1Btn.setText("1: Винтовка");
                weapon2Btn.setText("[2: Топор]");
            }
        });

        Table topRow = new Table();
        topRow.add(tabBtn).width(100).height(48).padRight(15);
        topRow.add(weapon1Btn).width(155).height(48).padRight(10);
        topRow.add(weapon2Btn).width(140).height(48);

        hudTable.add(topRow).top().right().pad(15).colspan(2).expandX();
        hudTable.row();

        hudTable.add().expand().colspan(2);
        hudTable.row();

        // Нижняя панель: левый стик (ходьба) и правый стик (прицел) + кнопка АТАКА
        moveTouchpad = new Touchpad(10f, skin);
        aimTouchpad = new Touchpad(10f, skin);

        TextButton fireBtn = new TextButton("АТАКА", skin);
        fireBtn.addListener(new InputListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                Network.PlayerState me = players.get(myId);
                if (me != null && me.alive && attackCooldown <= 0f) {
                    performAttack(me);
                }
                return true;
            }
        });

        Table rightControls = new Table();
        rightControls.add(fireBtn).width(135).height(60).padBottom(14).row();
        rightControls.add(aimTouchpad).size(150);
        hudTable.add(moveTouchpad).bottom().left().pad(25).size(150);
        hudTable.add(rightControls).bottom().right().pad(25);
        mobileHudStage.addActor(hudTable);
    }
    @Override
    public void render(float delta) {
        Gdx.gl.glClearColor(0.015f, 0.015f, 0.025f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        if (!joined) {
            uiStage.act(delta);
            uiStage.draw();
            return;
        }
        if (attackCooldown > 0) attackCooldown -= delta;
        viewport.apply();
        camera.update();
        Network.PlayerState me = players.get(myId);
        List<Vector2> conePoints = new ArrayList<>();
        Set<Integer> spottedPlayers = new HashSet<>();
        if (me != null && me.alive) {
            handleInput(me, delta);
            Vector2 start = new Vector2(me.x, me.y);
            int rayCount = 80;
            float coneHalfAngle = 19f * MathUtils.degreesToRadians;
            float maxLightDist = 1500f;
            for (int i = 0; i <= rayCount; i++) {
                float t = (float) i / rayCount;
                float rayAngle = me.angle - coneHalfAngle + t * (coneHalfAngle * 2f);
                GameMap.RayResult res = map.castRay(start, rayAngle, maxLightDist, players.values(), myId);
                conePoints.add(res.hitPoint);
                if (res.hitPlayerId != -1) {
                    spottedPlayers.add(res.hitPlayerId);
                }
            }
        }
        shapeRenderer.setProjectionMatrix(camera.combined);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        if (me != null && me.alive) {
            shapeRenderer.setColor(1f, 0.95f, 0.7f, 0.14f);
            shapeRenderer.circle(me.x, me.y, 68f);
            shapeRenderer.setColor(1f, 0.95f, 0.65f, 0.28f);
            for (int i = 0; i < conePoints.size() - 1; i++) {
                Vector2 p1 = conePoints.get(i);
                Vector2 p2 = conePoints.get(i + 1);
                shapeRenderer.triangle(me.x, me.y, p1.x, p1.y, p2.x, p2.y);
            }
        }
        for (int i = tracers.size - 1; i >= 0; i--) {
            BulletTracer tr = tracers.get(i);
            tr.timer -= delta;
            float alpha = Math.max(0f, tr.timer / tr.maxTime);
            shapeRenderer.setColor(1f, 0.85f, 0.2f, alpha * 0.6f);
            shapeRenderer.rectLine(tr.startX, tr.startY, tr.endX, tr.endY, 6f);
            shapeRenderer.setColor(1f, 1f, 1f, alpha);
            shapeRenderer.rectLine(tr.startX, tr.startY, tr.endX, tr.endY, 2.5f);
            shapeRenderer.circle(tr.endX, tr.endY, 6f * alpha);
            if (tr.timer <= 0) tracers.removeIndex(i);
        }
        for (int i = axeSwings.size - 1; i >= 0; i--) {
            AxeSwing sw = axeSwings.get(i);
            sw.timer -= delta;
            float alpha = Math.max(0f, sw.timer / sw.maxTime);
            float axeRange = 58f;
            float halfArc = 55f * MathUtils.degreesToRadians;
            int segments = 14;
            shapeRenderer.setColor(0.95f, 0.25f, 0.2f, alpha * 0.45f);
            for (int s = 0; s < segments; s++) {
                float a1 = sw.angle - halfArc + (float) s / segments * (halfArc * 2f);
                float a2 = sw.angle - halfArc + (float) (s + 1) / segments * (halfArc * 2f);
                float x1 = sw.x + MathUtils.cos(a1) * axeRange;
                float y1 = sw.y + MathUtils.sin(a1) * axeRange;
                float x2 = sw.x + MathUtils.cos(a2) * axeRange;
                float y2 = sw.y + MathUtils.sin(a2) * axeRange;
                shapeRenderer.triangle(sw.x, sw.y, x1, y1, x2, y2);
            }
            if (sw.timer <= 0) axeSwings.removeIndex(i);
        }
        if (me != null && !me.alive && killerPosForMe != null && myDeathPos != null) {
            shapeRenderer.setColor(1f, 0.1f, 0.1f, 0.45f);
            shapeRenderer.rectLine(myDeathPos.x, myDeathPos.y, killerPosForMe.x, killerPosForMe.y, 5f);
            drawTopDownSoldier(killerPosForMe.x, killerPosForMe.y, 0f, 1, Color.RED, Color.FIREBRICK);
        }
        for (Rectangle w : map.walls) {
            shapeRenderer.setColor(0.14f, 0.16f, 0.22f, 1f);
            shapeRenderer.rect(w.x, w.y, w.width, w.height);
            shapeRenderer.setColor(0.24f, 0.27f, 0.35f, 1f);
            shapeRenderer.rect(w.x + 2, w.y + 2, w.width - 4, w.height - 4);
        }
        if (me != null && me.alive) {
            drawTopDownSoldier(me.x, me.y, me.angle, selectedWeapon, new Color(0.15f, 0.65f, 0.95f, 1f), new Color(0.1f, 0.4f, 0.65f, 1f));
        }
        for (Integer spottedId : spottedPlayers) {
            Network.PlayerState spotted = players.get(spottedId);
            if (spotted != null && spotted.alive) {
                drawTopDownSoldier(spotted.x, spotted.y, spotted.angle, spotted.weaponType, new Color(0.95f, 0.45f, 0.15f, 1f), new Color(0.65f, 0.25f, 0.08f, 1f));
            }
        }
        shapeRenderer.end();
        Gdx.gl.glDisable(GL20.GL_BLEND);
        game.batch.setProjectionMatrix(camera.combined);
        game.batch.begin();
        for (int i = deathMarkers.size - 1; i >= 0; i--) {
            DeathMarker dm = deathMarkers.get(i);
            dm.timer -= delta;
            game.font.setColor(Color.RED);
            game.font.draw(game.batch, "УБИТ", dm.x - 25, dm.y + 30);
            if (dm.timer <= 0) deathMarkers.removeIndex(i);
        }
        if (me != null && me.alive && !game.mobileControls) {
            game.font.setColor(Color.LIGHT_GRAY);
            String weaponText = (selectedWeapon == 1)
                ? "[1] Винтовка (активна, +1 очко)   |   [2] Топор (+2 очка)"
                : "[1] Винтовка (+1 очко)   |   [2] Топор (активен, +2 очка)";
            game.font.draw(game.batch, weaponText, 26, 38);
        }
        if (me != null && !me.alive) {
            game.font.setColor(Color.SALMON);
            game.font.draw(game.batch, "ВЫ УБИТЫ! Красным отмечена позиция убийцы...", GameMap.MAP_WIDTH / 2f - 210, GameMap.MAP_HEIGHT - 30);
        }
        game.batch.end();
        if (game.mobileControls) {
            mobileHudStage.act(delta);
            mobileHudStage.draw();
        }
        if (Gdx.input.isKeyPressed(Input.Keys.TAB) || mobileTabPressed) {
            drawLeaderboard();
        }
    }
    private void drawTopDownSoldier(float x, float y, float angleRad, int weaponType, Color armorColor, Color darkArmorColor) {
        float cos = MathUtils.cos(angleRad);
        float sin = MathUtils.sin(angleRad);
        float rx = sin;
        float ry = -cos;
        float bpX = x - cos * 8f;
        float bpY = y - sin * 8f;
        shapeRenderer.setColor(0.18f, 0.20f, 0.22f, 1f);
        shapeRenderer.circle(bpX + rx * 4f, bpY + ry * 4f, 5.5f);
        shapeRenderer.circle(bpX - rx * 4f, bpY - ry * 4f, 5.5f);
        shapeRenderer.setColor(darkArmorColor);
        shapeRenderer.circle(x + rx * 10f, y + ry * 10f, 6.5f);
        shapeRenderer.circle(x - rx * 10f, y - ry * 10f, 6.5f);
        shapeRenderer.setColor(armorColor);
        shapeRenderer.rectLine(x - rx * 9f, y - ry * 9f, x + rx * 9f, y + ry * 9f, 11f);
        Color skinColor = new Color(0.88f, 0.72f, 0.58f, 1f);
        if (weaponType == 2) {
            float rHandX = x + cos * 11f + rx * 7f;
            float rHandY = y + sin * 11f + ry * 7f;
            shapeRenderer.setColor(darkArmorColor);
            shapeRenderer.rectLine(x + rx * 10f, y + ry * 10f, rHandX, rHandY, 4.5f);
            shapeRenderer.setColor(skinColor);
            shapeRenderer.circle(rHandX, rHandY, 3f);
            float lHandX = x + cos * 7f - rx * 10f;
            float lHandY = y + sin * 7f - ry * 10f;
            shapeRenderer.setColor(darkArmorColor);
            shapeRenderer.rectLine(x - rx * 10f, y - ry * 10f, lHandX, lHandY, 4.5f);
            shapeRenderer.setColor(skinColor);
            shapeRenderer.circle(lHandX, lHandY, 3f);
            float axeBaseX = rHandX - cos * 3f;
            float axeBaseY = rHandY - sin * 3f;
            float axeTipX = rHandX + cos * 14f - rx * 4f;
            float axeTipY = rHandY + sin * 14f - ry * 4f;
            shapeRenderer.setColor(0.38f, 0.24f, 0.14f, 1f);
            shapeRenderer.rectLine(axeBaseX, axeBaseY, axeTipX, axeTipY, 2.8f);
            float bladeHeadX = axeTipX - cos * 2f;
            float bladeHeadY = axeTipY - sin * 2f;
            shapeRenderer.setColor(0.75f, 0.80f, 0.85f, 1f);
            shapeRenderer.triangle(
                bladeHeadX, bladeHeadY,
                bladeHeadX + cos * 4f - rx * 7f, bladeHeadY + sin * 4f - ry * 7f,
                bladeHeadX - cos * 4f - rx * 6f, bladeHeadY - sin * 4f - ry * 6f
            );
        } else {
            float rHandX = x + cos * 8f + rx * 5f;
            float rHandY = y + sin * 8f + ry * 5f;
            shapeRenderer.setColor(darkArmorColor);
            shapeRenderer.rectLine(x + rx * 10f, y + ry * 10f, rHandX, rHandY, 4.5f);
            shapeRenderer.setColor(skinColor);
            shapeRenderer.circle(rHandX, rHandY, 3f);
            float lHandX = x + cos * 14f + rx * 2f;
            float lHandY = y + sin * 14f + ry * 2f;
            shapeRenderer.setColor(darkArmorColor);
            shapeRenderer.rectLine(x - rx * 10f, y - ry * 10f, lHandX, lHandY, 4.5f);
            shapeRenderer.setColor(skinColor);
            shapeRenderer.circle(lHandX, lHandY, 3f);
            float gunStartX = x + cos * 2f + rx * 3.5f;
            float gunStartY = y + sin * 2f + ry * 3.5f;
            float gunEndX = x + cos * 23f + rx * 3.5f;
            float gunEndY = y + sin * 23f + ry * 3.5f;
            shapeRenderer.setColor(0.12f, 0.13f, 0.15f, 1f);
            shapeRenderer.rectLine(gunStartX, gunStartY, gunEndX, gunEndY, 3.2f);
            shapeRenderer.setColor(0.45f, 0.48f, 0.52f, 1f);
            shapeRenderer.rectLine(gunEndX - cos * 3f, gunEndY - sin * 3f, gunEndX + cos * 2f, gunEndY + sin * 2f, 2.2f);
        }
        shapeRenderer.setColor(0.15f, 0.17f, 0.20f, 1f);
        shapeRenderer.circle(x + cos * 1f, y + sin * 1f, 7.5f);
        shapeRenderer.setColor(armorColor);
        shapeRenderer.circle(x + cos * 0.5f, y + sin * 0.5f, 6.2f);
        shapeRenderer.setColor(0.8f, 0.92f, 1f, 0.85f);
        shapeRenderer.rectLine(
            x + cos * 5.5f - rx * 3.5f, y + sin * 5.5f - ry * 3.5f,
            x + cos * 5.5f + rx * 3.5f, y + sin * 5.5f + ry * 3.5f,
            2.2f
        );
    }
    private void handleInput(Network.PlayerState me, float delta) {
        float dx = 0, dy = 0;
        if (game.mobileControls) {
            dx = moveTouchpad.getKnobPercentX();
            dy = moveTouchpad.getKnobPercentY();
            float aimX = aimTouchpad.getKnobPercentX();
            float aimY = aimTouchpad.getKnobPercentY();
            if (Math.abs(aimX) > 0.15f || Math.abs(aimY) > 0.15f) {
                me.angle = MathUtils.atan2(aimY, aimX);
            }
        } else {
            if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_1)) selectedWeapon = 1;
            if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_2)) selectedWeapon = 2;
            if (Gdx.input.isKeyPressed(Input.Keys.W)) dy += 1;
            if (Gdx.input.isKeyPressed(Input.Keys.S)) dy -= 1;
            if (Gdx.input.isKeyPressed(Input.Keys.A)) dx -= 1;
            if (Gdx.input.isKeyPressed(Input.Keys.D)) dx += 1;
            Vector3 mouseWorld = viewport.unproject(new Vector3(Gdx.input.getX(), Gdx.input.getY(), 0));
            me.angle = MathUtils.atan2(mouseWorld.y - me.y, mouseWorld.x - me.x);
            if (Gdx.input.justTouched() && Gdx.input.isButtonPressed(Input.Buttons.LEFT) && attackCooldown <= 0f) {
                performAttack(me);
            }
        }
        if (dx != 0 || dy != 0) {
            Vector2 dir = new Vector2(dx, dy);
            if (dir.len() > 1f) dir.nor();
            float nextX = me.x + dir.x * moveSpeed * delta;
            float nextY = me.y + dir.y * moveSpeed * delta;
            if (!map.collidesWithWall(nextX, me.y, GameMap.PLAYER_RADIUS)) me.x = nextX;
            if (!map.collidesWithWall(me.x, nextY, GameMap.PLAYER_RADIUS)) me.y = nextY;
        }
        me.weaponType = selectedWeapon;
        Network.PlayerState update = new Network.PlayerState();
        update.id = me.id;
        update.x = me.x;
        update.y = me.y;
        update.angle = me.angle;
        update.weaponType = selectedWeapon;
        sendToServer(update);
    }
    private void performAttack(Network.PlayerState me) {
        if (selectedWeapon == 2) {
            attackCooldown = 0.45f;
            axeSwings.add(new AxeSwing(me.x, me.y, me.angle));
        } else {
            attackCooldown = 0.25f;
            float gunMuzzleX = me.x + MathUtils.cos(me.angle) * 23f + MathUtils.sin(me.angle) * 3.5f;
            float gunMuzzleY = me.y + MathUtils.sin(me.angle) * 23f - MathUtils.cos(me.angle) * 3.5f;
            GameMap.RayResult localHit = map.castRay(new Vector2(me.x, me.y), me.angle, 1500f, players.values(), myId);
            tracers.add(new BulletTracer(gunMuzzleX, gunMuzzleY, localHit.hitPoint.x, localHit.hitPoint.y));
        }
        Network.ShootRequest shoot = new Network.ShootRequest();
        shoot.targetX = me.x + MathUtils.cos(me.angle) * 500f;
        shoot.targetY = me.y + MathUtils.sin(me.angle) * 500f;
        shoot.weaponType = selectedWeapon;
        sendToServer(shoot);
    }
    private void drawLeaderboard() {
        OrthographicCamera hudCam = new OrthographicCamera(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        hudCam.position.set(Gdx.graphics.getWidth() / 2f, Gdx.graphics.getHeight() / 2f, 0);
        hudCam.update();
        Gdx.gl.glEnable(GL20.GL_BLEND);
        shapeRenderer.setProjectionMatrix(hudCam.combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(0, 0, 0, 0.8f);
        float w = 440, h = 320;
        float x = (Gdx.graphics.getWidth() - w) / 2f;
        float y = (Gdx.graphics.getHeight() - h) / 2f;
        shapeRenderer.rect(x, y, w, h);
        shapeRenderer.end();
        Gdx.gl.glDisable(GL20.GL_BLEND);
        List<Network.PlayerState> sorted = new ArrayList<>(players.values());
        sorted.sort(Comparator.comparingInt((Network.PlayerState p) -> p.kills).reversed());
        game.batch.setProjectionMatrix(hudCam.combined);
        game.batch.begin();
        game.font.setColor(Color.GOLD);
        game.font.draw(game.batch, "ТАБЛИЦА РЕКОРДОВ (Ник | Очки | Смерти)", x + 20, y + h - 20);
        game.font.setColor(Color.WHITE);
        float rowY = y + h - 55;
        for (Network.PlayerState p : sorted) {
            game.font.draw(game.batch, p.nickname + "   —   " + p.kills + "  /  " + p.deaths, x + 20, rowY);
            rowY -= 28;
        }
        game.batch.end();
    }
    @Override
    public void resize(int width, int height) {
        viewport.update(width, height, true);
        uiStage.getViewport().update(width, height, true);
        mobileHudStage.getViewport().update(width, height, true);
    }
    @Override
    public void dispose() {
        try { if (socket != null) socket.close(); } catch (IOException ignored) {}
        shapeRenderer.dispose();
        uiStage.dispose();
        mobileHudStage.dispose();
    }
}
