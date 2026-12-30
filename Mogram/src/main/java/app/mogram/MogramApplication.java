package app.mogram;

import android.graphics.Typeface;

import org.lsposed.hiddenapibypass.HiddenApiBypass;
import org.telegram.messenger.ApplicationLoader;

import java.lang.reflect.Field;
import java.util.Map;

public final class MogramApplication extends ApplicationLoader {
    private MogramUpdates updates;
    @Override
    protected String onGetApplicationId() {
        return BuildConfig.APPLICATION_ID;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        updates = new MogramUpdates(this);
        installFont();
        org.telegram.messenger.mogram.MogPlugins.engine = (source, command, argument, locale, settings) -> {
            if (!com.chaquo.python.Python.isStarted()) {
                com.chaquo.python.Python.start(new com.chaquo.python.android.AndroidPlatform(this));
            }
            return com.chaquo.python.Python.getInstance().getModule("mog_runtime")
                    .callAttr("dispatch", source, command, argument, locale, settings).toString();
        };
    }

    @Override
    public void onResume() {
        if (updates != null) updates.onResume();
    }

    // Nunito вместо системного Roboto во всём клиенте (как шрифт из exteraGram)
    private void installFont() {
        try {
            HiddenApiBypass.addHiddenApiExemptions("L");
            Typeface regular = Typeface.createFromAsset(getAssets(), "fonts/nunito_regular.ttf");
            Typeface medium = Typeface.createFromAsset(getAssets(), "fonts/rmedium.ttf");
            setStatic("DEFAULT", regular);
            setStatic("SANS_SERIF", regular);
            setStatic("DEFAULT_BOLD", medium);
            Field mapField = Typeface.class.getDeclaredField("sSystemFontMap");
            mapField.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, Typeface> map = (Map<String, Typeface>) mapField.get(null);
            map.put("sans-serif", regular);
            map.put("sans-serif-medium", medium);
            map.put("sans-serif-bold", medium);
            android.util.Log.i("MogFont", "installed");
        } catch (Throwable e) {
            android.util.Log.e("MogFont", "failed", e);
        }
    }

    private static void setStatic(String name, Typeface value) throws Exception {
        Field field = Typeface.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }
}
