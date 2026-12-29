"""Makes the 26.3 source from the 1.21.11 one: python3 tools/port263.py <1.21.11 project> <26.3 project>
Only src/ and tools/ are written. build.gradle and gradle.properties of the 26.3 project are its own.
Every replacement must be found, so a change that no longer fits is noticed instead of lost."""
import re, shutil, sys
from pathlib import Path
a, b = Path(sys.argv[1]), Path(sys.argv[2])
shutil.copytree(a/'src', b/'src', dirs_exist_ok=True)
J = b/'src/main/java/phckd/doomscrolly'

EVERYWHERE = [
    (r'import net\.minecraft\.client\.gui\.GuiGraphics;', 'import net.minecraft.client.gui.GuiGraphicsExtractor;'),
    (r'\bGuiGraphics\b', 'GuiGraphicsExtractor'),
    (r'\.drawCenteredString\(', '.centeredText('), (r'\.drawString\(', '.text('),
    (r'\b(mc|minecraft|getInstance\(\))\.screen\b(?!\()', r'\1.gui.screen()'),
    (r'\bmc\.setScreen\(', 'mc.gui.setScreen('),
    (r'\bmc\.getOverlay\(\)', 'mc.gui.overlay()'),
    (r'\b(mc|minecraft)\.options\.hideGui\b', r'\1.gui.hud.isHidden()'),
    (r'\bGLFW\.GLFW_KEY_ENTER\b', 'InputConstants.KEY_RETURN'), (r'\bGLFW\.GLFW_KEY_KP_ENTER\b', 'InputConstants.KEY_NUMPADENTER'),
    (r'\bGLFW\.GLFW_KEY_(\w+)', r'InputConstants.KEY_\1'),
    (r'mc\.resizeDisplay\(\)', 'mc.resizeGui()'),
    # the mouse: left is 1 now, the wheel stays 2
    (r'\b(press|hold|release)Mouse\(0\)', r'\1Mouse(1)'),
]
def edit(name, *subs):
    p = J/name; s = p.read_text()
    for old, new in subs:
        assert s.count(old) == 1, (name, s.count(old), old)
        s = s.replace(old, new)
    p.write_text(s)

for p in (b/'src').rglob('*.java'):
    s = p.read_text()
    for old, new in EVERYWHERE: s = re.sub(old, new, s)
    if 'InputConstants.' in s and 'import com.mojang.blaze3d.platform.InputConstants;' not in s:
        s = re.sub(r'(package [^;]+;\n\n)', r'\1import com.mojang.blaze3d.platform.InputConstants;\n', s, count=1)
    if 'GLFW.' not in s: s = s.replace('import org.lwjgl.glfw.GLFW;\n', '')
    p.write_text(s)

edit('Doomscrolly.java',
    ('import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;', 'import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;'),
    ('KeyBindingHelper.registerKeyBinding(k)', 'KeyMappingHelper.registerKeyMapping(k)'),
    ('import org.lwjgl.glfw.GLFW;', 'import org.lwjgl.sdl.SDLVideo;'),
    ('GLFW.glfwIconifyWindow(', 'SDLVideo.SDL_MinimizeWindow('), ('GLFW.glfwRestoreWindow(w)', 'SDLVideo.SDL_RestoreWindow(w)'),
    ('if (GLFW.glfwGetWindowAttrib(w, GLFW.GLFW_FOCUSED) == 0) GLFW.glfwFocusWindow(w);', 'if (!mc.getWindow().isFocused()) SDLVideo.SDL_RaiseWindow(w);'),
    ('if (button != 0 || mc.gui.overlay() != null) return false;', 'if (button != InputConstants.MOUSE_BUTTON_LEFT || mc.gui.overlay() != null) return false;'),
    ('if (button == 2) return', 'if (button == InputConstants.MOUSE_BUTTON_MIDDLE) return'))
edit('Phone.java',
    ('import com.mojang.blaze3d.platform.NativeImage;\n', ''),
    ('import com.mojang.blaze3d.textures.FilterMode;\nimport com.mojang.blaze3d.textures.GpuTexture;\nimport com.mojang.blaze3d.textures.TextureFormat;\n',
     'import com.mojang.renderpearl.api.GpuFormat;\nimport com.mojang.renderpearl.api.textures.FilterMode;\nimport com.mojang.renderpearl.api.textures.GpuTexture;\n'),
    ('f.pixels, NativeImage.Format.RGBA, 0,', 'f.pixels, 0,'), ('TextureFormat.RGBA8,', 'GpuFormat.RGBA8_UNORM,'))
edit('PhoneScreen.java',
    ('public void renderBackground(', 'public void extractBackground('), ('public void render(', 'public void extractRenderState('),
    ('if (e.button() != 0) return false;', 'if (e.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;'),
    ('	// ---- keys ----\n', '''	// ---- keys ----

	/** The game only sends typed letters to a screen that asks for them. */
	@Override
	public void tick() {
		minecraft.textInputManager().onTextInputFocusChange(this, typing());
	}

	/** Keeps the game's own shortcuts (Friends, on O) out of what's being typed. */
	@Override
	public boolean isInputCaptured() {
		return typing();
	}
'''))
def res(name, *subs):
    p = b/'src/main/resources'/name; s = p.read_text()
    for old, new in subs: assert s.count(old) == 1, (name, old); s = s.replace(old, new)
    p.write_text(s)
res('doomscrolly.mixins.json', ('JAVA_21', 'JAVA_25'))
res('fabric.mod.json', ('~1.21.11', '~26.3'), ('">=21"', '">=25"'), ('>=0.18.0', '>=0.20.0'))
# a real check of typing: the game must have asked the system for letters
t = b/'src/gametest/java/phckd/doomscrolly/test/RoughTest.java'; s = t.read_text()
old = '			shot("r2-typed");\n'; assert s.count(old) == 1
t.write_text(s.replace(old, old + '			say("letters are asked for: " + c.computeOnClient(mc -> org.lwjgl.sdl.SDLKeyboard.SDL_TextInputActive(mc.getWindow().handle())));\n')
    .replace('			shot("r3-skipped");\n', '			shot("r3-skipped");\n			say("and not after: " + c.computeOnClient(mc -> org.lwjgl.sdl.SDLKeyboard.SDL_TextInputActive(mc.getWindow().handle())));\n'))
left = [f'{p.name}: {l.strip()}' for p in (b/'src').rglob('*.java') for l in p.read_text().split('\n') if 'GLFW' in l or 'glfw' in l]
print('ported' + (', still GLFW in: ' + str(left) if left else ''))
