package phckd.doomscrolly;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Small hard-edged pictures, drawn as blocks. */
enum Icon {
	HEART(".##.##.", "#######", "#######", "#######", ".#####.", "..###..", "...#..."),
	PAUSE("##.##", "##.##", "##.##", "##.##", "##.##", "##.##", "##.##"),
	PLAY("#....", "###..", "####.", "#####", "####.", "###..", "#...."),
	SOUND("...#....", "..##..#.", "####...#", "####.#.#", "####...#", "..##..#.", "...#...."),
	MUTED("...#....", "..##....", "####.#.#", "####..#.", "####.#.#", "..##....", "...#....");

	private final String[] rows;

	Icon(String... rows) {
		this.rows = rows;
	}

	int w() { return rows[0].length(); }

	/** With its middle at a spot; block is the size of one of its blocks. */
	void draw(GuiGraphicsExtractor g, int cx, int cy, int block, int color) {
		int x0 = cx - w() * block / 2, y0 = cy - rows.length * block / 2;
		for (int y = 0; y < rows.length; y++) {
			String r = rows[y];
			for (int x = 0; x < r.length(); x++) {
				if (r.charAt(x) != '#') continue;
				int from = x;
				while (x + 1 < r.length() && r.charAt(x + 1) == '#') x++;
				g.fill(x0 + from * block, y0 + y * block, x0 + (x + 1) * block, y0 + (y + 1) * block, color);
			}
		}
	}
}
