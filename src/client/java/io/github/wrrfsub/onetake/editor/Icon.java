package io.github.wrrfsub.onetake.editor;

/** Pictures from the Lucide icon font, see font/lucide-license.txt. */
enum Icon {
	UNDO('\uE2A0'), REDO('\uE29F'), PLAY('\uE13F'), PAUSE('\uE131'), START('\uE242'), PLUS('\uE140'), KEYFRAME('\uE5E6'),
	TRASH('\uE18D'), MUSIC('\uE125'), FOLDER('\uE246'), FILM('\uE0D4'), CLAPPER('\uE29A'), SPARKLES('\uE416'), SEND('\uE04E'),
	STOP('\uE16A'), DOWN('\uE071'), COPY('\uE0A2'), SCISSORS('\uE151'), LOOP('\uE149'), MAXIMIZE('\uE116'), MINIMIZE('\uE11E'),
	GRID('\uE0EC'), CAMERA('\uE068'), CHECK('\uE070'), ORBIT('\uE3EA'), ZOOM_IN('\uE1B5'), ZOOM_OUT('\uE1B6'), KEYBOARD('\uE283'),
	RESTART('\uE148'), ALERT('\uE07B'), UP('\uE495'), RIGHT('\uE494'), LEFT('\uE493'), EYE('\uE0BE'), WRENCH('\uE1B0'),
	PANEL('\uE435'), STEP_BACK('\uE3EC'), STEP_FORWARD('\uE3ED'), PREVIOUS('\uE162'), NEXT('\uE163'), SEARCH('\uE154'), CLOCK('\uE08B'), USER('\uE19E'),
	USERS('\uE1A3'), RECORD('\uE348'), TEXT('\uE197'), IMAGE('\uE0F9'), HISTORY('\uE1F4'), GAUGE('\uE1BE'), EXIT('\uE111'), PALETTE('\uE1DC'), WAND('\uE35A'),
	MAGNET('\uE2B4'), FLAG('\uE0D6'), VOLUME('\uE1AA'), BLEND('\uE5A0'), BOLT('\uE1B3'), BRUSH('\uE2E6'), PASTE('\uE3EB'), TRIM_START('\uE45C'),
	TRIM_END('\uE45A'), NEW('\uE0CD'), MINUS('\uE11F'), FIT('\uE441'), COLLAPSED('\uE073'), DRUM('\uE561'), LAYERS('\uE52D');

	private final String text;

	Icon(char code) {
		this.text = String.valueOf(code);
	}

	String text() {
		return text;
	}
}
