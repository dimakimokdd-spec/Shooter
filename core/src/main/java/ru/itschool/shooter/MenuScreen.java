package ru.itschool.shooter;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.*;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.viewport.ScreenViewport;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class MenuScreen extends ScreenAdapter {
    private final ShooterGame game;
    private final Stage stage;
    private final Skin skin;
    private TextField ipField;
    private Label statusLabel;

    // Фоновое прослушивание доступных серверов в локальной сети
    private volatile boolean listeningDiscovery = true;
    private DatagramSocket listenerSocket;
    private final Map<String, ServerInfo> discoveredServers = new ConcurrentHashMap<>();

    // Всплывающие окна (вкладка серверов и окно создания сервера)
    private Table serverListModal;
    private Table serverRowsTable;
    private Table createServerModal;

    private static class ServerInfo {
        String name;
        String ip;
        int playerCount;
        long lastSeenMs;
    }

    public MenuScreen(ShooterGame game) {
        this.game = game;
        this.stage = new Stage(new ScreenViewport());
        Gdx.input.setInputProcessor(stage);
        this.skin = createBasicSkin();

        buildUI();
        buildServerListModal();
        buildCreateServerModal();
        startDiscoveryListener();
    }

    private Skin createBasicSkin() {
        Skin s = new Skin();
        s.add("default-font", game.font);

        Pixmap pixmap = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        pixmap.setColor(Color.WHITE);
        pixmap.fill();
        s.add("white", new Texture(pixmap));
        pixmap.dispose();

        TextButton.TextButtonStyle btnStyle = new TextButton.TextButtonStyle();
        btnStyle.up = new TextureRegionDrawable(new TextureRegion(s.get("white", Texture.class))).tint(Color.DARK_GRAY);
        btnStyle.down = new TextureRegionDrawable(new TextureRegion(s.get("white", Texture.class))).tint(Color.GRAY);
        btnStyle.over = new TextureRegionDrawable(new TextureRegion(s.get("white", Texture.class))).tint(new Color(0.35f, 0.35f, 0.35f, 1f));
        btnStyle.font = game.font;
        s.add("default", btnStyle);

        TextField.TextFieldStyle tfStyle = new TextField.TextFieldStyle();
        tfStyle.font = game.font;
        tfStyle.fontColor = Color.WHITE;
        tfStyle.background = new TextureRegionDrawable(new TextureRegion(s.get("white", Texture.class))).tint(new Color(0.2f, 0.2f, 0.2f, 1f));
        tfStyle.cursor = new TextureRegionDrawable(new TextureRegion(s.get("white", Texture.class))).tint(Color.YELLOW);
        s.add("default", tfStyle);

        Label.LabelStyle lblStyle = new Label.LabelStyle(game.font, Color.WHITE);
        s.add("default", lblStyle);

        Pixmap bgPix = new Pixmap(140, 140, Pixmap.Format.RGBA8888);
        bgPix.setColor(1f, 1f, 1f, 0.18f);
        bgPix.fillCircle(70, 70, 68);
        bgPix.setColor(1f, 1f, 1f, 0.4f);
        bgPix.drawCircle(70, 70, 68);
        Texture bgTex = new Texture(bgPix);
        bgPix.dispose();

        Pixmap knobPix = new Pixmap(56, 56, Pixmap.Format.RGBA8888);
        knobPix.setColor(1f, 1f, 1f, 0.55f);
        knobPix.fillCircle(28, 28, 26);
        Texture knobTex = new Texture(knobPix);
        knobPix.dispose();

        Touchpad.TouchpadStyle tpStyle = new Touchpad.TouchpadStyle();
        tpStyle.background = new TextureRegionDrawable(new TextureRegion(bgTex));
        tpStyle.knob = new TextureRegionDrawable(new TextureRegion(knobTex));
        s.add("default", tpStyle);

        return s;
    }

    private void buildUI() {
        Table root = new Table();
        root.setFillParent(true);
        stage.addActor(root);

        // Верхняя панель: слева квадратная кнопка списка серверов, справа управление и звук
        Table topBar = new Table();

        TextButton serversSquareBtn = new TextButton("LAN", skin);
        serversSquareBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                refreshServerListUI();
                serverListModal.setVisible(true);
                createServerModal.setVisible(false);
            }
        });

        TextButton controlBtn = new TextButton(getControlButtonText(), skin);
        controlBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                game.mobileControls = !game.mobileControls;
                controlBtn.setText(getControlButtonText());
            }
        });

        TextButton soundBtn = new TextButton(getSoundButtonText(), skin);
        soundBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                game.soundEnabled = !game.soundEnabled;
                soundBtn.setText(getSoundButtonText());
            }
        });

        topBar.add(serversSquareBtn).size(54, 54).left().expandX();
        topBar.add(controlBtn).padRight(15).height(46).width(340);
        topBar.add(soundBtn).height(46).width(240);

        root.add(topBar).top().fillX().pad(20).colspan(2);
        root.row();

        // Центральный блок: слева ввод IP и кнопка "Присоединиться", справа "Создать игру"
        Table centerTable = new Table();

        Table leftCol = new Table();
        ipField = new TextField("127.0.0.1", skin);
        ipField.setMessageText("Введите IP сервера...");
        TextButton joinBtn = new TextButton("Присоединиться", skin);
        joinBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                connectToGame(ipField.getText().trim());
            }
        });
        leftCol.add(ipField).width(260).height(45).padBottom(10).row();
        leftCol.add(joinBtn).width(260).height(50);

        TextButton createBtn = new TextButton("Создать игру", skin);
        createBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                createServerModal.setVisible(true);
                serverListModal.setVisible(false);
            }
        });

        centerTable.add(leftCol).padRight(40);
        centerTable.add(createBtn).width(240).height(105);

        root.add(centerTable).expand().center().colspan(2);
        root.row();

        statusLabel = new Label("", skin);
        statusLabel.setColor(Color.SCARLET);
        root.add(statusLabel).bottom().padBottom(30).colspan(2);
    }

    // Вкладка со списком всех доступных серверов в локальной сети
    private void buildServerListModal() {
        serverListModal = new Table();
        serverListModal.setFillParent(true);
        serverListModal.setVisible(false);
        serverListModal.setBackground(new TextureRegionDrawable(new TextureRegion(skin.get("white", Texture.class)))
            .tint(new Color(0f, 0f, 0f, 0.78f)));

        Table panel = new Table();
        panel.setBackground(new TextureRegionDrawable(new TextureRegion(skin.get("white", Texture.class)))
            .tint(new Color(0.14f, 0.16f, 0.20f, 1f)));
        panel.pad(25);

        Label title = new Label("Доступные серверы в локальной сети (Wi-Fi / LAN)", skin);
        title.setColor(Color.GOLD);

        serverRowsTable = new Table();

        TextButton refreshBtn = new TextButton("Обновить", skin);
        refreshBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                refreshServerListUI();
            }
        });

        TextButton closeBtn = new TextButton("Закрыть", skin);
        closeBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                serverListModal.setVisible(false);
            }
        });

        Table btnRow = new Table();
        btnRow.add(refreshBtn).width(160).height(44).padRight(15);
        btnRow.add(closeBtn).width(160).height(44);

        panel.add(title).padBottom(18).row();
        panel.add(serverRowsTable).minWidth(520).minHeight(220).padBottom(18).row();
        panel.add(btnRow);

        serverListModal.add(panel);
        stage.addActor(serverListModal);
    }

    private void refreshServerListUI() {
        serverRowsTable.clear();
        long now = System.currentTimeMillis();
        // Удаляем серверы, от которых не было сигнала более 3 секунд
        discoveredServers.entrySet().removeIf(entry -> now - entry.getValue().lastSeenMs > 3000L);

        if (discoveredServers.isEmpty()) {
            Label emptyLbl = new Label("Активных серверов в сети не найдено...", skin);
            emptyLbl.setColor(Color.LIGHT_GRAY);
            serverRowsTable.add(emptyLbl).pad(20);
            return;
        }

        for (ServerInfo info : discoveredServers.values()) {
            Label infoLabel = new Label(info.name + "  [" + info.ip + "]  —  Игроков: " + info.playerCount, skin);
            TextButton connectRowBtn = new TextButton("Войти", skin);
            connectRowBtn.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    ipField.setText(info.ip);
                    serverListModal.setVisible(false);
                    connectToGame(info.ip);
                }
            });
            serverRowsTable.add(infoLabel).left().expandX().padRight(15).padBottom(10);
            serverRowsTable.add(connectRowBtn).width(110).height(40).padBottom(10).row();
        }
    }
    // Всплывающее окно с вводом названия сервера при его создании
    private void buildCreateServerModal() {
        createServerModal = new Table();
        createServerModal.setFillParent(true);
        createServerModal.setVisible(false);
        createServerModal.setBackground(new TextureRegionDrawable(new TextureRegion(skin.get("white", Texture.class)))
            .tint(new Color(0f, 0f, 0f, 0.78f)));
        Table panel = new Table();
        panel.setBackground(new TextureRegionDrawable(new TextureRegion(skin.get("white", Texture.class)))
            .tint(new Color(0.14f, 0.16f, 0.20f, 1f)));
        panel.pad(28);
        Label title = new Label("Введите название вашего сервера:", skin);
        title.setColor(Color.GOLD);
        TextField serverNameField = new TextField("Сервер Игрока", skin);
        serverNameField.setMessageText("Название сервера...");
        TextButton startHostBtn = new TextButton("Запустить", skin);
        startHostBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                String srvName = serverNameField.getText().trim();
                try {
                    game.localServer = new GameServer(srvName);
                    game.localServer.start();
                    createServerModal.setVisible(false);
                    connectToGame("127.0.0.1");
                } catch (Exception e) {
                    createServerModal.setVisible(false);
                    statusLabel.setText("Ошибка запуска сервера: " + e.getMessage());
                }
            }
        });
        TextButton cancelBtn = new TextButton("Отмена", skin);
        cancelBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                createServerModal.setVisible(false);
            }
        });
        Table btnRow = new Table();
        btnRow.add(startHostBtn).width(165).height(45).padRight(15);
        btnRow.add(cancelBtn).width(165).height(45);
        panel.add(title).padBottom(15).row();
        panel.add(serverNameField).width(350).height(46).padBottom(20).row();
        panel.add(btnRow);
        createServerModal.add(panel);
        stage.addActor(createServerModal);
    }
    private void startDiscoveryListener() {
        new Thread(() -> {
            try {
                listenerSocket = new DatagramSocket(null);
                listenerSocket.setReuseAddress(true);
                listenerSocket.bind(new InetSocketAddress(Network.DISCOVERY_PORT));
                byte[] buf = new byte[512];
                while (listeningDiscovery && !listenerSocket.isClosed()) {
                    DatagramPacket packet = new DatagramPacket(buf, buf.length);
                    listenerSocket.receive(packet);
                    String msg = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8);
                    if (msg.startsWith("SHOOTER_LAN|")) {
                        String[] parts = msg.split("\\|");
                        if (parts.length >= 3) {
                            String senderIp = packet.getAddress().getHostAddress();
                            ServerInfo info = new ServerInfo();
                            info.name = parts[1];
                            info.ip = senderIp;
                            try {
                                info.playerCount = Integer.parseInt(parts[2]);
                            } catch (NumberFormatException e) {
                                info.playerCount = 0;
                            }
                            info.lastSeenMs = System.currentTimeMillis();
                            discoveredServers.put(senderIp, info);
                            if (serverListModal != null && serverListModal.isVisible()) {
                                Gdx.app.postRunnable(this::refreshServerListUI);
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }).start();
    }
    private String getControlButtonText() {
        return game.mobileControls ? "Выбранное управление: Телефон" : "Выбранное управление: ПК";
    }
    private String getSoundButtonText() {
        return game.soundEnabled ? "Звуковые волны: ВКЛ" : "Звуковые волны: ВЫКЛ";
    }

    private void connectToGame(String ip) {
        try {
            listeningDiscovery = false;
            if (listenerSocket != null && !listenerSocket.isClosed()) {
                listenerSocket.close();
            }
            game.setScreen(new GameScreen(game, ip, skin));
        } catch (Exception e) {
            statusLabel.setText("Не удалось подключиться к " + ip);
        }
    }
    @Override
    public void render(float delta) {
        Gdx.gl.glClearColor(0.08f, 0.08f, 0.1f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        stage.act(delta);
        stage.draw();
    }
    @Override
    public void resize(int width, int height) {
        stage.getViewport().update(width, height, true);
    }
    @Override
    public void dispose() {
        listeningDiscovery = false;
        if (listenerSocket != null && !listenerSocket.isClosed()) {
            listenerSocket.close();
        }
        stage.dispose();
    }
}
