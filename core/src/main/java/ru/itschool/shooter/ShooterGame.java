package ru.itschool.shooter;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Game;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;

public class ShooterGame extends Game {
    public SpriteBatch batch;
    public BitmapFont font;
    public boolean soundEnabled = true;
    public boolean mobileControls = false;
    public GameServer localServer;

    private static final String RUSSIAN_CHARS =
        "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ" +
            "абвгдеёжзийклмнопрстуфхцчшщъыьэюя" +
            "ABCDEFGHIJKLMNOPQRSTUVWXYZ" +
            "abcdefghijklmnopqrstuvwxyz" +
            "0123456789.,!?:;-—_()[]{}<>/\\|@#$%^&*+=~`'\" ";

    @Override
    public void create() {
        batch = new SpriteBatch();
        font = createCyrillicFont(18);
        // Автоматически включаем сенсорное управление при запуске на Android
        mobileControls = (Gdx.app.getType() == Application.ApplicationType.Android);
        setScreen(new MenuScreen(this));
    }

    private BitmapFont createCyrillicFont(int size) {
        FileHandle fontFile = Gdx.files.internal("arial.ttf");
        if (!fontFile.exists()) {
            fontFile = Gdx.files.absolute("C:/Windows/Fonts/arial.ttf");
        }
        if (fontFile.exists()) {
            FreeTypeFontGenerator generator = new FreeTypeFontGenerator(fontFile);
            FreeTypeFontGenerator.FreeTypeFontParameter parameter = new FreeTypeFontGenerator.FreeTypeFontParameter();
            parameter.size = size;
            parameter.characters = RUSSIAN_CHARS;
            BitmapFont generated = generator.generateFont(parameter);
            generator.dispose();
            return generated;
        }
        BitmapFont fallback = new BitmapFont();
        fallback.getData().setScale(1.3f);
        return fallback;
    }

    @Override
    public void dispose() {
        if (localServer != null) localServer.stop();
        batch.dispose();
        font.dispose();
    }
}
