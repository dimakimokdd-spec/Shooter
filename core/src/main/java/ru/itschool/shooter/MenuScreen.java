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

public class MenuScreen extends ScreenAdapter {
    private final ShooterGame game;
    private final Stage stage;
    private final Skin skin;
    private TextField ipField;
    private Label statusLabel;

    public MenuScreen(ShooterGame game) {
        this.game = game;
        this.stage = new Stage(new ScreenViewport());
        Gdx.input.setInputProcessor(stage);
        this.skin = createBasicSkin();

        buildUI();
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

        // Текстуры для виртуальных стиков (Touchpad) в мобильном управлении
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

        // Верхняя панель: переключатель управления (ПК / Телефон) и настройки звука
        Table topBar = new Table();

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

        topBar.add(controlBtn).padRight(15).height(42).width(240);
        topBar.add(soundBtn).height(42).width(240);

        root.add(topBar).top().right().pad(20).colspan(2).expandX();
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
                try {
                    game.localServer = new GameServer();
                    game.localServer.start();
                    connectToGame("127.0.0.1");
                } catch (Exception e) {
                    statusLabel.setText("Ошибка запуска сервера: " + e.getMessage());
                }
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

    private String getControlButtonText() {
        return game.mobileControls ? "Управление: Телефон" : "Управление: ПК";
    }

    private String getSoundButtonText() {
        return game.soundEnabled ? "Настройки: Звук ВКЛ" : "Настройки: Звук ВЫКЛ";
    }

    private void connectToGame(String ip) {
        try {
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
        stage.dispose();
    }
}
