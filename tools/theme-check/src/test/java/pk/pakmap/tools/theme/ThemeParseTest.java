package pk.pakmap.tools.theme;

import org.junit.BeforeClass;
import org.junit.Test;
import org.oscim.awt.AwtGraphics;
import org.oscim.theme.ExternalRenderTheme;
import org.oscim.theme.IRenderTheme;
import org.oscim.theme.ThemeLoader;

import java.io.File;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** Both PakMap themes must parse with the same VTM code the app uses. */
public class ThemeParseTest {

    private final File dir = new File(System.getProperty("themes.dir"));

    @BeforeClass
    public static void initGraphics() {
        System.setProperty("java.awt.headless", "true");
        AwtGraphics.init();
    }

    private void check(String name) throws Exception {
        File f = new File(dir, name);
        assertTrue("missing " + f, f.isFile());
        IRenderTheme theme = ThemeLoader.load(new ExternalRenderTheme(f.getAbsolutePath()));
        assertNotNull(theme);
        assertTrue("theme has no levels/rules", theme.getLevels() > 0);
    }

    @Test
    public void dayThemeParses() throws Exception {
        check("pakmap-day.xml");
    }

    @Test
    public void nightThemeParses() throws Exception {
        check("pakmap-night.xml");
    }
}
