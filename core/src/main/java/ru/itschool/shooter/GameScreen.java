package ru.itschool.shooter;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.*;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntSet;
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
    private final List<Network.PickupItem> pickups = new ArrayList<>();
    private final Array<DeathMarker> deathMarkers = new Array<>();
    private final Array<BulletTracer> tracers = new Array<>();
    private final Array<AxeSwing> axeSwings = new Array<>();
    private final Array<SoundRipple> soundRipples = new Array<>();

    private final Array<Vector2> conePoints = new Array<>();
    private final IntSet spottedPlayers = new IntSet();

    private int myId = -1;
    private boolean joined = false;
    private int chosenColorIndex = 0;
    private int lastTakenMask = -1;
    private final float moveSpeed = 225f;
    private float attackCooldown = 0f;
    private int selectedWeapon = 1; // 1 - винтовка, 2 - топор

    // Боезапас и перезарядка
    private static final int MAX_MAG_AMMO = 6;
    private int currentAmmo = MAX_MAG_AMMO;
    private int reserveAmmo = 18;
    private boolean isReloading = false;
    private float reloadTimer = 0f;
    private static final float RELOAD_DURATION = 1.4f;

    private Vector2 killerPosForMe = null;
    private Vector2 myDeathPos = null;

    private final Stage uiStage;
    private final Stage mobileHudStage;
    private final Skin skin;

    // UI выпадающего списка цветов
    private final Array<Texture> colorUiTextures = new Array<>();
    private Table colorDropdownPanel;
    private Image selectedColorPreview;
    private Label selectedColorLabel;

    // Элементы сенсорного управления
    private Touchpad moveTouchpad;
    private Touchpad aimTouchpad;
    private TextButton weapon1Btn;
    private TextButton weapon2Btn;
    private boolean mobileTabPressed = false;

    // 15 контрастных базовых цветов (радуга + нейтральные и яркие тона)
    private static final Color[] ARMOR_COLORS = {
        new Color(0.95f, 0.15f, 0.15f, 1f), // 0: Красный
        new Color(1.00f, 0.50f, 0.00f, 1f), // 1: Оранжевый
        new Color(1.00f, 0.90f, 0.05f, 1f), // 2: Жёлтый
        new Color(0.15f, 0.85f, 0.20f, 1f), // 3: Зелёный
        new Color(0.20f, 0.85f, 1.00f, 1f), // 4: Голубой
        new Color(0.15f, 0.35f, 0.98f, 1f), // 5: Синий
        new Color(0.65f, 0.15f, 0.95f, 1f), // 6: Фиолетовый
        new Color(1.00f, 0.35f, 0.75f, 1f), // 7: Розовый
        new Color(0.96f, 0.96f, 0.96f, 1f), // 8: Белый
        new Color(0.55f, 0.58f, 0.62f, 1f), // 9: Серый
        new Color(0.60f, 0.32f, 0.12f, 1f), // 10: Коричневый
        new Color(0.55f, 1.00f, 0.10f, 1f), // 11: Салатовый
        new Color(0.05f, 0.85f, 0.65f, 1f), // 12: Бирюзовый
        new Color(0.95f, 0.10f, 0.55f, 1f), // 13: Малиновый
        new Color(0.95f, 0.82f, 0.55f, 1f)  // 14: Бежевый
    };

    private static final Color[] DARK_ARMOR_COLORS = {
        new Color(0.60f, 0.06f, 0.06f, 1f), // 0: Тёмно-красный
        new Color(0.65f, 0.28f, 0.00f, 1f), // 1: Тёмно-оранжевый
        new Color(0.65f, 0.56f, 0.00f, 1f), // 2: Тёмно-жёлтый
        new Color(0.06f, 0.52f, 0.10f, 1f), // 3: Тёмно-зелёный
        new Color(0.08f, 0.52f, 0.65f, 1f), // 4: Тёмно-голубой
        new Color(0.06f, 0.18f, 0.65f, 1f), // 5: Тёмно-синий
        new Color(0.40f, 0.06f, 0.62f, 1f), // 6: Тёмно-фиолетовый
        new Color(0.65f, 0.16f, 0.45f, 1f), // 7: Тёмно-розовый
        new Color(0.65f, 0.65f, 0.68f, 1f), // 8: Светло-серый (для белого)
        new Color(0.32f, 0.34f, 0.38f, 1f), // 9: Тёмно-серый
        new Color(0.36f, 0.18f, 0.05f, 1f), // 10: Тёмно-коричневый
        new Color(0.32f, 0.65f, 0.04f, 1f), // 11: Тёмно-салатовый
        new Color(0.02f, 0.52f, 0.38f, 1f), // 12: Тёмно-бирюзовый
        new Color(0.60f, 0.04f, 0.32f, 1f), // 13: Тёмно-малиновый
        new Color(0.62f, 0.50f, 0.30f, 1f)  // 14: Тёмно-бежевый
    };

    private static final String[] COLOR_NAMES = {
        "Красный", "Оранжевый", "Жёлтый", "Зелёный", "Голубой",
        "Синий", "Фиолетовый", "Розовый", "Белый", "Серый",
        "Коричневый", "Салатовый", "Бирюзовый", "Малиновый", "Бежевый"
    };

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
        boolean isMine;
        final float maxTime = 0.14f;

        BulletTracer(float startX, float startY, float endX, float endY, boolean isMine) {
            this.startX = startX;
            this.startY = startY;
            this.endX = endX;
            this.endY = endY;
            this.isMine = isMine;
            this.timer = maxTime;
        }
    }

    private static class AxeSwing {
        float x, y, angle, timer;
        boolean isMine;
        final float maxTime = 0.18f;

        AxeSwing(float x, float y, float angle, boolean isMine) {
            this.x = x;
            this.y = y;
            this.angle = angle;
            this.isMine = isMine;
            this.timer = maxTime;
        }
    }

    private static class SoundRipple {
        float directionAngle;
        float timer;
        final float maxTime = 0.55f;

        SoundRipple(float directionAngle) {
            this.directionAngle = directionAngle;
            this.timer = maxTime;
        }
    }

    public GameScreen(ShooterGame game, String serverIp, Skin skin) throws IOException, ClassNotFoundException {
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

        Object first = in.readObject();
        if (first instanceof Integer) {
            myId = (Integer) first;
        }

        new Thread(this::listenServer).start();
        setupMobileControls();
        setupNicknamePrompt();
    }

    private void listenServer() {
        try {
            while (!socket.isClosed()) {
                Object obj = in.readObject();
                if (obj instanceof Network.WorldState) {
                    Network.WorldState ws = (Network.WorldState) obj;
                    players.clear();
                    players.putAll(ws.players);
                    synchronized (pickups) {
                        pickups.clear();
                        pickups.addAll(ws.pickups);
                    }

                    if (!joined && colorDropdownPanel != null) {
                        int currentMask = computeTakenColorsMask();
                        if (currentMask != lastTakenMask) {
                            lastTakenMask = currentMask;
                            Gdx.app.postRunnable(this::rebuildColorDropdown);
                        }
                    }

                    Network.PlayerState me = players.get(myId);
                    if (me != null && me.alive && killerPosForMe != null) {
                        killerPosForMe = null;
                        myDeathPos = null;
                        currentAmmo = MAX_MAG_AMMO;
                        reserveAmmo = 18;
                        isReloading = false;
                    }
                } else if (obj instanceof Network.ShootEvent) {
                    Network.ShootEvent se = (Network.ShootEvent) obj;
                    if (se.shooterId != myId) {
                        Gdx.app.postRunnable(() -> {
                            if (se.weaponType == 2) {
                                axeSwings.add(new AxeSwing(se.startX, se.startY, se.angle, false));
                            } else {
                                tracers.add(new BulletTracer(se.startX, se.startY, se.endX, se.endY, false));
                            }
                            Network.PlayerState me = players.get(myId);
                            if (game.soundEnabled && me != null && me.alive) {
                                float dist = Vector2.dst(me.x, me.y, se.startX, se.startY);
                                if (dist > 68f) {
                                    float dirAngle = MathUtils.atan2(se.startY - me.y, se.startX - me.x);
                                    soundRipples.add(new SoundRipple(dirAngle));
                                }
                            }
                        });
                    }
                } else if (obj instanceof Network.AmmoPickupEvent) {
                    Network.AmmoPickupEvent ev = (Network.AmmoPickupEvent) obj;
                    if (ev.playerId == myId) {
                        Gdx.app.postRunnable(() -> reserveAmmo += ev.ammoAdded);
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
    private Texture createColorSquareTexture(Color color, boolean crossedOut) {
        int size = 38;
        Pixmap pm = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        pm.setColor(0.1f, 0.1f, 0.12f, 1f);
        pm.fillRectangle(0, 0, size, size);
        pm.setColor(color);
        pm.fillRectangle(2, 2, size - 4, size - 4);
        if (crossedOut) {
            pm.setColor(Color.RED);
            for (int offset = -2; offset <= 2; offset++) {
                pm.drawLine(3 + offset, 3, size - 4 + offset, size - 4);
                pm.drawLine(3 + offset, size - 4, size - 4 + offset, 3);
            }
        }
        Texture tex = new Texture(pm);
        pm.dispose();
        colorUiTextures.add(tex);
        return tex;
    }
    private int computeTakenColorsMask() {
        int mask = 0;
        for (Network.PlayerState p : players.values()) {
            if (p.colorIndex >= 0 && p.colorIndex < ARMOR_COLORS.length) {
                mask |= (1 << p.colorIndex);
            }
        }
        return mask;
    }
    private boolean isColorTaken(int colorIdx) {
        for (Network.PlayerState p : players.values()) {
            if (p.colorIndex == colorIdx) return true;
        }
        return false;
    }
    private void rebuildColorDropdown() {
        if (colorDropdownPanel == null) return;
        colorDropdownPanel.clear();
        if (isColorTaken(chosenColorIndex)) {
            for (int i = 0; i < ARMOR_COLORS.length; i++) {
                if (!isColorTaken(i)) {
                    chosenColorIndex = i;
                    break;
                }
            }
        }
        if (selectedColorPreview != null) {
            selectedColorPreview.setDrawable(new TextureRegionDrawable(
                createColorSquareTexture(ARMOR_COLORS[chosenColorIndex], isColorTaken(chosenColorIndex))
            ));
        }
        if (selectedColorLabel != null) {
            selectedColorLabel.setText("Цвет: " + COLOR_NAMES[chosenColorIndex] + "  ▼");
        }
        for (int i = 0; i < ARMOR_COLORS.length; i++) {
            final int idx = i;
            boolean taken = isColorTaken(idx);
            Texture squareTex = createColorSquareTexture(ARMOR_COLORS[idx], taken);
            ImageButton squareBtn = new ImageButton(new TextureRegionDrawable(squareTex));
            if (!taken) {
                squareBtn.addListener(new ClickListener() {
                    @Override
                    public void clicked(InputEvent event, float x, float y) {
                        chosenColorIndex = idx;
                        colorDropdownPanel.setVisible(false);
                        rebuildColorDropdown();
                    }
                });
            }
            colorDropdownPanel.add(squareBtn).size(40, 40).pad(4);
            if ((i + 1) % 5 == 0) {
                colorDropdownPanel.row();
            }
        }
    }
    private void setupNicknamePrompt() {
        Gdx.input.setInputProcessor(uiStage);
        Table table = new Table();
        table.setFillParent(true);
        Label label = new Label("Введите никнейм и выберите цвет формы:", skin);
        TextField nickField = new TextField("", skin);
        Texture whiteTex = skin.get("white", Texture.class);
        Table dropdownHeader = new Table();
        dropdownHeader.setTouchable(Touchable.enabled);
        dropdownHeader.setBackground(new TextureRegionDrawable(whiteTex).tint(Color.DARK_GRAY));
        selectedColorPreview = new Image(createColorSquareTexture(ARMOR_COLORS[chosenColorIndex], false));
        selectedColorLabel = new Label("Цвет: " + COLOR_NAMES[chosenColorIndex] + "  ▼", skin);
        dropdownHeader.add(selectedColorPreview).size(28, 28).padLeft(10).padRight(10);
        dropdownHeader.add(selectedColorLabel).expandX().left().padRight(10);
        dropdownHeader.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                rebuildColorDropdown();
                colorDropdownPanel.setVisible(!colorDropdownPanel.isVisible());
            }
        });
        colorDropdownPanel = new Table();
        colorDropdownPanel.setBackground(new TextureRegionDrawable(whiteTex).tint(new Color(0.18f, 0.20f, 0.24f, 1f)));
        colorDropdownPanel.pad(6);
        colorDropdownPanel.setVisible(false);
        rebuildColorDropdown();
        TextButton playBtn = new TextButton("Войти в игру", skin);
        playBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                String nick = nickField.getText().trim();
                if (!nick.isEmpty()) {
                    Network.JoinRequest req = new Network.JoinRequest();
                    req.nickname = nick;
                    req.colorIndex = chosenColorIndex;
                    sendToServer(req);
                    joined = true;
                    Gdx.input.setInputProcessor(game.mobileControls ? mobileHudStage : null);
                }
            }
        });
        table.add(label).padBottom(15).row();
        table.add(nickField).width(280).height(45).padBottom(10).row();
        table.add(dropdownHeader).width(280).height(45).padBottom(4).row();
        table.add(colorDropdownPanel).width(280).padBottom(14).row();
        table.add(playBtn).width(220).height(48);
        uiStage.addActor(table);
    }
    private void setupMobileControls() {
        Table hudTable = new Table();
        hudTable.setFillParent(true);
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
        TextButton reloadBtn = new TextButton("R", skin);
        reloadBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                startReload();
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
        topRow.add(tabBtn).width(95).height(48).padRight(10);
        topRow.add(reloadBtn).width(60).height(48).padRight(10);
        topRow.add(weapon1Btn).width(155).height(48).padRight(10);
        topRow.add(weapon2Btn).width(140).height(48);
        hudTable.add(topRow).top().right().pad(15).colspan(2).expandX();
        hudTable.row();
        hudTable.add().expand().colspan(2);
        hudTable.row();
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
    private boolean isPointInMyLight(Network.PlayerState me, float px, float py, float nearLightRadius, float coneHalfAngle, float maxLightDist) {
        if (me == null || !me.alive) return false;
        Vector2 start = new Vector2(me.x, me.y);
        Vector2 target = new Vector2(px, py);
        float dist = start.dst(target);
        float angleToPoint = MathUtils.atan2(py - me.y, px - me.x);
        GameMap.RayResult wallCheck = map.castRay(start, angleToPoint, dist, null, myId);
        if (wallCheck.hitPoint.dst(start) < dist - 4f) {
            return false;
        }
        if (dist <= nearLightRadius) return true;
        if (dist <= maxLightDist) {
            float angleDiff = Math.abs(MathUtils.atan2(
                MathUtils.sin(angleToPoint - me.angle),
                MathUtils.cos(angleToPoint - me.angle)
            ));
            return angleDiff <= coneHalfAngle;
        }
        return false;
    }
    private float getPlayerKd(Network.PlayerState p) {
        if (p.kills <= 0) return 0f;
        return (float) p.kills / Math.max(1, p.deaths);
    }
    private IntSet getLeadersByKd() {
        IntSet leaders = new IntSet();
        float maxKd = 0f;
        for (Network.PlayerState p : players.values()) {
            float kd = getPlayerKd(p);
            if (kd > maxKd + 0.0001f) {
                maxKd = kd;
                leaders.clear();
                leaders.add(p.id);
            } else if (maxKd > 0f && Math.abs(kd - maxKd) <= 0.0001f) {
                leaders.add(p.id);
            }
        }
        return leaders;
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
        if (isReloading) {
            reloadTimer -= delta;
            if (reloadTimer <= 0f) {
                isReloading = false;
                int needed = MAX_MAG_AMMO - currentAmmo;
                int toLoad = Math.min(needed, reserveAmmo);
                currentAmmo += toLoad;
                reserveAmmo -= toLoad;
            }
        }
        viewport.apply();
        camera.update();
        Network.PlayerState me = players.get(myId);
        conePoints.clear();
        spottedPlayers.clear();
        float nearLightRadius = 68f;
        float coneHalfAngle = 19f * MathUtils.degreesToRadians;
        float maxLightDist = 1500f;
        if (me != null && me.alive) {
            handleInput(me, delta);
            Vector2 start = new Vector2(me.x, me.y);
// 1. Обнаружение врагов в конусе фонарика
            int rayCount = 80;
            for (int i = 0; i <= rayCount; i++) {
                float t = (float) i / rayCount;
                float rayAngle = me.angle - coneHalfAngle + t * (coneHalfAngle * 2f);
                GameMap.RayResult res = map.castRay(start, rayAngle, maxLightDist, players.values(), myId);
                conePoints.add(res.hitPoint);
                if (res.hitPlayerId != -1) {
                    spottedPlayers.add(res.hitPlayerId);
                }
            }
// 2. Обнаружение врагов в ближнем круге света вокруг игрока
            for (Network.PlayerState other : players.values()) {
                if (!other.alive || other.id == myId) continue;
                Vector2 otherPos = new Vector2(other.x, other.y);
                float dist = start.dst(otherPos);
                if (dist <= nearLightRadius + GameMap.PLAYER_RADIUS) {
                    float angleToOther = MathUtils.atan2(other.y - me.y, other.x - me.x);
                    GameMap.RayResult wallCheck = map.castRay(start, angleToOther, dist, null, myId);
                    if (wallCheck.hitPoint.dst(start) >= dist - GameMap.PLAYER_RADIUS) {
                        spottedPlayers.add(other.id);
                    }
                }
            }
        }
        shapeRenderer.setProjectionMatrix(camera.combined);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        if (me != null && me.alive) {
            shapeRenderer.setColor(1f, 0.95f, 0.7f, 0.14f);
            shapeRenderer.circle(me.x, me.y, nearLightRadius);
// Звуковые волны на краю ореола света в сторону выстрела/удара
            for (int i = soundRipples.size - 1; i >= 0; i--) {
                SoundRipple sr = soundRipples.get(i);
                sr.timer -= delta;
                float progress = 1f - (sr.timer / sr.maxTime);
                float alpha = Math.max(0f, sr.timer / sr.maxTime);
                float waveRadius = nearLightRadius + progress * 22f;
                float arcHalf = 28f * MathUtils.degreesToRadians;
                int waveSegs = 12;
                shapeRenderer.setColor(0.4f, 0.85f, 1f, alpha * 0.75f);
                for (int s = 0; s < waveSegs; s++) {
                    float a1 = sr.directionAngle - arcHalf + (float) s / waveSegs * (arcHalf * 2f);
                    float a2 = sr.directionAngle - arcHalf + (float) (s + 1) / waveSegs * (arcHalf * 2f);
                    shapeRenderer.rectLine(
                        me.x + MathUtils.cos(a1) * waveRadius,
                        me.y + MathUtils.sin(a1) * waveRadius,
                        me.x + MathUtils.cos(a2) * waveRadius,
                        me.y + MathUtils.sin(a2) * waveRadius,
                        3.5f
                    );
                }
                if (sr.timer <= 0f) soundRipples.removeIndex(i);
            }
// Конус света от фонарика
            shapeRenderer.setColor(1f, 0.95f, 0.65f, 0.28f);
            for (int i = 0; i < conePoints.size - 1; i++) {
                Vector2 p1 = conePoints.get(i);
                Vector2 p2 = conePoints.get(i + 1);
                shapeRenderer.triangle(me.x, me.y, p1.x, p1.y, p2.x, p2.y);
            }
// Отрисовка аптечек и коробок патронов
            synchronized (pickups) {
                for (Network.PickupItem item : pickups) {
                    if (isPointInMyLight(me, item.x, item.y, nearLightRadius + 10f, coneHalfAngle, maxLightDist)) {
                        drawPickup(item);
                    }
                }
            }
        }
// Отрисовка СВОИХ выстрелов и взмахов топора
        for (int i = tracers.size - 1; i >= 0; i--) {
            BulletTracer tr = tracers.get(i);
            tr.timer -= delta;
            if (tr.isMine) {
                float alpha = Math.max(0f, tr.timer / tr.maxTime);
                shapeRenderer.setColor(1f, 0.85f, 0.2f, alpha * 0.6f);
                shapeRenderer.rectLine(tr.startX, tr.startY, tr.endX, tr.endY, 6f);
                shapeRenderer.setColor(1f, 1f, 1f, alpha);
                shapeRenderer.rectLine(tr.startX, tr.startY, tr.endX, tr.endY, 2.5f);
                shapeRenderer.circle(tr.endX, tr.endY, 6f * alpha);
            }
            if (tr.timer <= 0) tracers.removeIndex(i);
        }
        for (int i = axeSwings.size - 1; i >= 0; i--) {
            AxeSwing sw = axeSwings.get(i);
            sw.timer -= delta;
            if (sw.isMine) {
                float alpha = Math.max(0f, sw.timer / sw.maxTime);
                float axeRange = 58f;
                float halfArc = 55f * MathUtils.degreesToRadians;
                int segments = 20;
                shapeRenderer.setColor(0.95f, 0.25f, 0.2f, alpha * 0.45f);
                for (int s = 0; s < segments; s++) {
                    float a1 = sw.angle - halfArc + (float) s / segments * (halfArc * 2f);
                    float a2 = sw.angle - halfArc + (float) (s + 1) / segments * (halfArc * 2f);
                    shapeRenderer.triangle(
                        sw.x, sw.y,
                        sw.x + MathUtils.cos(a1) * axeRange, sw.y + MathUtils.sin(a1) * axeRange,
                        sw.x + MathUtils.cos(a2) * axeRange, sw.y + MathUtils.sin(a2) * axeRange
                    );
                }
            }
            if (sw.timer <= 0) axeSwings.removeIndex(i);
        }
// ЧУЖИЕ ПАТРОНЫ И ВЗМАХИ ТОПОРА (попиксельная обрезка по свету через Stencil Buffer)
        if (me != null && me.alive) {
            shapeRenderer.end();
            Gdx.gl.glEnable(GL20.GL_STENCIL_TEST);
            Gdx.gl.glClearStencil(0);
            Gdx.gl.glClear(GL20.GL_STENCIL_BUFFER_BIT);
            Gdx.gl.glStencilFunc(GL20.GL_ALWAYS, 1, 0xFF);
            Gdx.gl.glStencilOp(GL20.GL_KEEP, GL20.GL_KEEP, GL20.GL_REPLACE);
            Gdx.gl.glColorMask(false, false, false, false);
            shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
            shapeRenderer.circle(me.x, me.y, nearLightRadius);
            for (int i = 0; i < conePoints.size - 1; i++) {
                Vector2 p1 = conePoints.get(i);
                Vector2 p2 = conePoints.get(i + 1);
                shapeRenderer.triangle(me.x, me.y, p1.x, p1.y, p2.x, p2.y);
            }
            shapeRenderer.end();
            Gdx.gl.glColorMask(true, true, true, true);
            Gdx.gl.glStencilFunc(GL20.GL_EQUAL, 1, 0xFF);
            Gdx.gl.glStencilOp(GL20.GL_KEEP, GL20.GL_KEEP, GL20.GL_KEEP);
            shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
            for (int i = tracers.size - 1; i >= 0; i--) {
                BulletTracer tr = tracers.get(i);
                if (!tr.isMine) {
                    float alpha = Math.max(0f, tr.timer / tr.maxTime);
                    shapeRenderer.setColor(1f, 0.85f, 0.2f, alpha * 0.6f);
                    shapeRenderer.rectLine(tr.startX, tr.startY, tr.endX, tr.endY, 6f);
                    shapeRenderer.setColor(1f, 1f, 1f, alpha);
                    shapeRenderer.rectLine(tr.startX, tr.startY, tr.endX, tr.endY, 2.5f);
                    shapeRenderer.circle(tr.endX, tr.endY, 6f * alpha);
                }
            }
            for (int i = axeSwings.size - 1; i >= 0; i--) {
                AxeSwing sw = axeSwings.get(i);
                if (!sw.isMine) {
                    float alpha = Math.max(0f, sw.timer / sw.maxTime);
                    float axeRange = 58f;
                    float halfArc = 55f * MathUtils.degreesToRadians;
                    int segments = 20;
                    shapeRenderer.setColor(0.95f, 0.25f, 0.2f, alpha * 0.45f);
                    for (int s = 0; s < segments; s++) {
                        float a1 = sw.angle - halfArc + (float) s / segments * (halfArc * 2f);
                        float a2 = sw.angle - halfArc + (float) (s + 1) / segments * (halfArc * 2f);
                        shapeRenderer.triangle(
                            sw.x, sw.y,
                            sw.x + MathUtils.cos(a1) * axeRange, sw.y + MathUtils.sin(a1) * axeRange,
                            sw.x + MathUtils.cos(a2) * axeRange, sw.y + MathUtils.sin(a2) * axeRange
                        );
                    }
                }
            }
            shapeRenderer.end();
            Gdx.gl.glDisable(GL20.GL_STENCIL_TEST);
            shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        }
// Индикатор позиции убийцы, пока игрок мертв
        if (me != null && !me.alive && killerPosForMe != null && myDeathPos != null) {
            shapeRenderer.setColor(1f, 0.1f, 0.1f, 0.45f);
            shapeRenderer.rectLine(myDeathPos.x, myDeathPos.y, killerPosForMe.x, killerPosForMe.y, 5f);
            drawTopDownSoldier(killerPosForMe.x, killerPosForMe.y, 0f, 1, Color.RED, Color.FIREBRICK, false, false, 100);
        }
// Стены лабиринта
        for (Rectangle w : map.walls) {
            shapeRenderer.setColor(0.14f, 0.16f, 0.22f, 1f);
            shapeRenderer.rect(w.x, w.y, w.width, w.height);
            shapeRenderer.setColor(0.24f, 0.27f, 0.35f, 1f);
            shapeRenderer.rect(w.x + 2, w.y + 2, w.width - 4, w.height - 4);
        }
        IntSet leaders = getLeadersByKd();
        boolean isTieLeader = leaders.size >= 2;
// Свой боец
        if (me != null && me.alive) {
            int cIdx = MathUtils.clamp(me.colorIndex, 0, ARMOR_COLORS.length - 1);
            boolean amILeader = leaders.contains(me.id);
            drawTopDownSoldier(me.x, me.y, me.angle, selectedWeapon, ARMOR_COLORS[cIdx], DARK_ARMOR_COLORS[cIdx], amILeader, isTieLeader, me.hp);
        }
// Враги в свете
        IntSet.IntSetIterator it = spottedPlayers.iterator();
        while (it.hasNext) {
            int spottedId = it.next();
            Network.PlayerState spotted = players.get(spottedId);
            if (spotted != null && spotted.alive) {
                int cIdx = MathUtils.clamp(spotted.colorIndex, 0, ARMOR_COLORS.length - 1);
                boolean isSpottedLeader = leaders.contains(spotted.id);
                drawTopDownSoldier(spotted.x, spotted.y, spotted.angle, spotted.weaponType, ARMOR_COLORS[cIdx], DARK_ARMOR_COLORS[cIdx], isSpottedLeader, isTieLeader, spotted.hp);
            }
        }
        shapeRenderer.end();
        Gdx.gl.glDisable(GL20.GL_BLEND);
// Надписи "УБИТ" и HUD патронов/здоровья
        game.batch.setProjectionMatrix(camera.combined);
        game.batch.begin();
        for (int i = deathMarkers.size - 1; i >= 0; i--) {
            DeathMarker dm = deathMarkers.get(i);
            dm.timer -= delta;
            game.font.setColor(Color.RED);
            game.font.draw(game.batch, "УБИТ", dm.x - 25, dm.y + 30);
            if (dm.timer <= 0) deathMarkers.removeIndex(i);
        }
        if (me != null && me.alive) {
            game.font.setColor(Color.LIGHT_GRAY);
            String ammoStr = isReloading
                ? "ПЕРЕЗАРЯДКА..."
                : ("Патроны: " + currentAmmo + " / " + reserveAmmo + " [R]");
            String hudLine = "HP: " + me.hp + "   |   " + ammoStr;
            if (!game.mobileControls) {
                hudLine += (selectedWeapon == 1)
                    ? "   |   [1] Винтовка (2 выстр.)   [2] Топор (ваншот, +2 очка)"
                    : "   |   [1] Винтовка   [2] Топор (активен, ваншот, +2 очка)";
            }
            game.font.draw(game.batch, hudLine, 26, 38);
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
    private void drawPickup(Network.PickupItem item) {
        if (item.type == 1) {
            shapeRenderer.setColor(Color.WHITE);
            shapeRenderer.rect(item.x - 10f, item.y - 10f, 20f, 20f);
            shapeRenderer.setColor(Color.SCARLET);
            shapeRenderer.rect(item.x - 2.5f, item.y - 7f, 5f, 14f);
            shapeRenderer.rect(item.x - 7f, item.y - 2.5f, 14f, 5f);
        } else {
            shapeRenderer.setColor(0.18f, 0.35f, 0.16f, 1f);
            shapeRenderer.rect(item.x - 11f, item.y - 8f, 22f, 16f);
            shapeRenderer.setColor(Color.GOLD);
            shapeRenderer.rect(item.x - 8f, item.y - 2f, 16f, 4f);
        }
    }
    private void drawTopDownSoldier(float x, float y, float angleRad, int weaponType, Color armorColor, Color darkArmorColor, boolean isLeader, boolean isTie, int hp) {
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
        if (isLeader) {
            float cy = y + 23f;
            if (isTie) {
// Ничья по КД: зелёный пупырчатый огурец над головой!
                shapeRenderer.setColor(0.12f, 0.42f, 0.10f, 1f);
                shapeRenderer.rectLine(x - 8f, cy + 2f, x + 8f, cy + 4f, 7.5f);
                shapeRenderer.setColor(0.22f, 0.72f, 0.18f, 1f);
                shapeRenderer.rectLine(x - 7.5f, cy + 2f, x + 7.5f, cy + 4f, 5.5f);
                shapeRenderer.setColor(0.45f, 0.92f, 0.30f, 1f);
                shapeRenderer.circle(x - 4f, cy + 3.5f, 1.1f);
                shapeRenderer.circle(x, cy + 2f, 1.1f);
                shapeRenderer.circle(x + 4f, cy + 4.5f, 1.1f);
                shapeRenderer.setColor(0.15f, 0.45f, 0.10f, 1f);
                shapeRenderer.rectLine(x + 8f, cy + 4f, x + 11f, cy + 6f, 1.8f);
            } else {
// Единоличный лидер: золотая корона
                shapeRenderer.setColor(Color.GOLD);
                shapeRenderer.rect(x - 7f, cy, 14f, 3.5f);
                shapeRenderer.triangle(x - 7f, cy + 3.5f, x - 4f, cy + 3.5f, x - 6.5f, cy + 8.5f);
                shapeRenderer.triangle(x - 2f, cy + 3.5f, x + 2f, cy + 3.5f, x, cy + 9.5f);
                shapeRenderer.triangle(x + 4f, cy + 3.5f, x + 7f, cy + 3.5f, x + 6.5f, cy + 8.5f);
            }
        }
        if (hp < 100) {
            shapeRenderer.setColor(0.2f, 0.2f, 0.2f, 0.8f);
            shapeRenderer.rect(x - 14f, y - 22f, 28f, 4f);
            shapeRenderer.setColor(hp > 50 ? Color.LIME : Color.SCARLET);
            shapeRenderer.rect(x - 14f, y - 22f, 28f * (hp / 100f), 4f);
        }
    }
    private void startReload() {
        if (!isReloading && currentAmmo < MAX_MAG_AMMO && reserveAmmo > 0) {
            isReloading = true;
            reloadTimer = RELOAD_DURATION;
        }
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
            if (Gdx.input.isKeyJustPressed(Input.Keys.R)) startReload();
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
            axeSwings.add(new AxeSwing(me.x, me.y, me.angle, true));
        } else {
            if (isReloading) return;
            if (currentAmmo <= 0) {
                startReload();
                return;
            }
            currentAmmo--;
            attackCooldown = 0.25f;
            float gunMuzzleX = me.x + MathUtils.cos(me.angle) * 23f + MathUtils.sin(me.angle) * 3.5f;
            float gunMuzzleY = me.y + MathUtils.sin(me.angle) * 23f - MathUtils.cos(me.angle) * 3.5f;
            GameMap.RayResult localHit = map.castRay(new Vector2(me.x, me.y), me.angle, 1500f, players.values(), myId);
            tracers.add(new BulletTracer(gunMuzzleX, gunMuzzleY, localHit.hitPoint.x, localHit.hitPoint.y, true));
            if (currentAmmo == 0 && reserveAmmo > 0) {
                startReload();
            }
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
        shapeRenderer.setColor(0, 0, 0, 0.82f);
        float w = 520, h = 340;
        float x = (Gdx.graphics.getWidth() - w) / 2f;
        float y = (Gdx.graphics.getHeight() - h) / 2f;
        shapeRenderer.rect(x, y, w, h);
        shapeRenderer.end();
        Gdx.gl.glDisable(GL20.GL_BLEND);
        List<Network.PlayerState> sorted = new ArrayList<>(players.values());
        sorted.sort((p1, p2) -> Float.compare(getPlayerKd(p2), getPlayerKd(p1)));
        game.batch.setProjectionMatrix(hudCam.combined);
        game.batch.begin();
        game.font.setColor(Color.GOLD);
        game.font.draw(game.batch, "ТАБЛИЦА РЕКОРДОВ (Ник | Очки | Смерти | КД)", x + 20, y + h - 20);
        game.font.setColor(Color.WHITE);
        float rowY = y + h - 55;
        for (Network.PlayerState p : sorted) {
            if (p.id == myId) {
                game.font.setColor(Color.SCARLET); // Ваша строка выделяется ярким красным цветом
            } else {
                game.font.setColor(Color.WHITE);
            }
            String kdText = String.format(Locale.US, "%.2f", getPlayerKd(p));
            game.font.draw(game.batch, p.nickname + "   —   " + p.kills + "  /  " + p.deaths + "   |   КД: " + kdText, x + 20, rowY);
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
        for (Texture t : colorUiTextures) {
            t.dispose();
        }
        colorUiTextures.clear();
        shapeRenderer.dispose();
        uiStage.dispose();
        mobileHudStage.dispose();
    }
}
