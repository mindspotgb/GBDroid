"""Aplica a navegacao por controle sobre o HeliBoard 4.2 original. Falha se o codigo mudou."""
from pathlib import Path
import shutil
here = Path(__file__).parent; src = here.parent/'HeliBoard-4.2/app/src/main'; k = src/'java/helium314/keyboard'
def edit(path, pairs):
    t = path.read_text(encoding='utf8')
    for a, b in pairs:
        assert t.count(a) == 1, (path.name, a, t.count(a)); t = t.replace(a, b)
    path.write_text(t, encoding='utf8', newline='\n')
edit(k/'keyboard/KeyboardView.java', [
('        onDrawKeyTopVisuals(key, canvas, paint, params);\n\n        canvas.translate(-keyDrawX, -keyDrawY);',
'''        onDrawKeyTopVisuals(key, canvas, paint, params);
        if (key == getHighlightedKey()) {
            onDrawHighlight(key, canvas);
        }

        canvas.translate(-keyDrawX, -keyDrawY);'''),
('    // Draw key background.\n', '''    /** GBDroid: key selected with the gamepad, if any. */
    @Nullable
    protected Key getHighlightedKey() {
        return null;
    }

    private void onDrawHighlight(@NonNull final Key key, @NonNull final Canvas canvas) {
        final float density = getResources().getDisplayMetrics().density;
        final float inset = 2 * density;
        final float radius = 6 * density;
        final int color = mColors.get(ColorType.ACTION_KEY_BACKGROUND);
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        paint.setAlpha(80);
        canvas.drawRoundRect(inset, inset, key.getDrawWidth() - inset, key.getHeight() - inset, radius, radius, paint);
        paint.setColor(mColors.get(ColorType.KEY_TEXT));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2 * density);
        canvas.drawRoundRect(inset, inset, key.getDrawWidth() - inset, key.getHeight() - inset, radius, radius, paint);
    }

    // Draw key background.
''')])
edit(k/'keyboard/MainKeyboardView.java', [
('        super.setKeyboard(keyboard);\n        mKeyDetector.setKeyboard(', '''        super.setKeyboard(keyboard);
        if (mGamepadKey != null) { // same place in the new layout (shift, symbols...)
            mGamepadKey = findNearestKey(keyboard, mGamepadX, mGamepadY);
        }
        mKeyDetector.setKeyboard('''),
('''        if (getKeyboard() == null) {
            return false;
        }
        if (mNonDistinct''', '''        if (getKeyboard() == null) {
            return false;
        }
        clearGamepadKey(); // finger takes over
        if (mNonDistinct'''),
('    public void cancelAllOngoingEvents() {\n', '''    // GBDroid: key selected with the gamepad. Coordinates are those of the keyboard (no padding).
    private Key mGamepadKey;
    private int mGamepadX; // column kept while moving vertically
    private int mGamepadY;

    @Override
    protected Key getHighlightedKey() {
        return mGamepadKey;
    }

    private static int centerX(final Key key) {
        return key.getX() + key.getWidth() / 2;
    }

    private static int centerY(final Key key) {
        return key.getY() + key.getHeight() / 2;
    }

    private static Key findNearestKey(final Keyboard keyboard, final int x, final int y) {
        Key nearest = null;
        int nearestDistance = Integer.MAX_VALUE;
        for (final Key key : keyboard.getSortedKeys()) {
            if (key.isSpacer() || !key.isEnabled()) continue;
            final int distance = key.squaredDistanceToEdge(x, y);
            if (distance < nearestDistance) {
                nearest = key;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    /** Neighbor of the key in the given KeyEvent direction, horizontally wrapping inside the row. */
    private static Key findNeighbor(final Keyboard keyboard, final Key from, final int column, final int direction) {
        final boolean horizontal = direction == android.view.KeyEvent.KEYCODE_DPAD_LEFT
                || direction == android.view.KeyEvent.KEYCODE_DPAD_RIGHT;
        final int sign = direction == android.view.KeyEvent.KEYCODE_DPAD_LEFT
                || direction == android.view.KeyEvent.KEYCODE_DPAD_UP ? -1 : 1;
        Key best = null;
        Key wrap = null;
        long bestScore = Long.MAX_VALUE;
        for (final Key key : keyboard.getSortedKeys()) {
            if (key == from || key.isSpacer() || !key.isEnabled()) continue;
            final int dy = centerY(key) - centerY(from);
            final boolean sameRow = Math.abs(dy) < from.getHeight() / 2;
            if (horizontal) {
                if (!sameRow) continue;
                final int dx = (centerX(key) - centerX(from)) * sign;
                if (dx > 0 && dx < bestScore) {
                    bestScore = dx;
                    best = key;
                }
                if (wrap == null || (centerX(key) - centerX(wrap)) * sign < 0) wrap = key;
            } else {
                if (sameRow || dy * sign <= 0) continue;
                final int outside = Math.max(0, Math.max(key.getX() - column, column - key.getX() - key.getWidth()));
                final long score = (long) Math.abs(dy) * 10000 + outside; // nearest row first
                if (score < bestScore) {
                    bestScore = score;
                    best = key;
                }
            }
        }
        return best != null ? best : wrap;
    }

    /** Returns true if the selection was hidden and is now visible. */
    public boolean showGamepadKey() {
        final Keyboard keyboard = getKeyboard();
        if (mGamepadKey != null || keyboard == null) return false;
        if (mGamepadX == 0 && mGamepadY == 0) {
            mGamepadX = keyboard.mOccupiedWidth / 2;
            mGamepadY = keyboard.mOccupiedHeight / 2;
        }
        mGamepadKey = findNearestKey(keyboard, mGamepadX, mGamepadY);
        invalidateAllKeys();
        return true;
    }

    public void moveGamepadKey(final int direction) {
        if (showGamepadKey() || mGamepadKey == null) return;
        final Key key = findNeighbor(getKeyboard(), mGamepadKey, mGamepadX, direction);
        if (key == null) return;
        if (Math.abs(centerY(key) - centerY(mGamepadKey)) < mGamepadKey.getHeight() / 2) mGamepadX = centerX(key);
        mGamepadY = centerY(key);
        mGamepadKey = key;
        invalidateAllKeys();
    }

    public void clearGamepadKey() {
        if (mGamepadKey == null) return;
        mGamepadKey = null;
        invalidateAllKeys();
    }

    /** Where a finger would press the selected key, in view coordinates. */
    public android.graphics.Point getGamepadKeyCenter() {
        if (mGamepadKey == null) return null;
        return new android.graphics.Point(centerX(mGamepadKey) + getPaddingLeft(), centerY(mGamepadKey) + getPaddingTop());
    }

    /** Where a finger at x, y would have to go for selecting the next popup key, or null without popup. */
    public android.graphics.Point getPopupTarget(final int x, final int y, final int direction) {
        if (!isShowingPopupKeysPanel() || !(mPopupKeysPanel instanceof PopupKeysKeyboardView)) return null;
        final PopupKeysKeyboardView popup = (PopupKeysKeyboardView) mPopupKeysPanel;
        final Keyboard keyboard = popup.getKeyboard();
        if (keyboard == null) return null;
        final int localX = popup.translateX(x) - popup.getPaddingLeft();
        final int localY = popup.translateY(y) - popup.getPaddingTop();
        final Key current = findNearestKey(keyboard, localX, localY);
        if (current == null) return null;
        final Key key = findNeighbor(keyboard, current, localX, direction);
        if (key == null) return null;
        return new android.graphics.Point(x + centerX(key) - localX, y + centerY(key) - localY);
    }

    public void cancelAllOngoingEvents() {
''')])
edit(k/'latin/LatinIME.java', [
('    // Hooks for hardware keyboard\n', '''    // GBDroid: gamepad navigation
    private final helium314.keyboard.keyboard.GamepadNavigator mGamepadNavigator =
            new helium314.keyboard.keyboard.GamepadNavigator(this);

    @Override
    public boolean onGenericMotionEvent(final android.view.MotionEvent event) {
        return mGamepadNavigator.onGenericMotionEvent(event) || super.onGenericMotionEvent(event);
    }

    // Hooks for hardware keyboard
'''),
('        if (mKeyboardActionListener.onKeyDown(keyCode, keyEvent))','        if (mGamepadNavigator.onKeyDown(keyCode, keyEvent) || mKeyboardActionListener.onKeyDown(keyCode, keyEvent))'),
('        if (mKeyboardActionListener.onKeyUp(keyCode, keyEvent))','        if (mGamepadNavigator.onKeyUp(keyCode) || mKeyboardActionListener.onKeyUp(keyCode, keyEvent))'),
('        super.onWindowHidden();\n','        super.onWindowHidden();\n        mGamepadNavigator.reset();\n')])
edit(src/'res/values/donottranslate.xml', [('name="english_ime_name" translatable="false">HeliBoard<','name="english_ime_name" translatable="false">HeliBoard GBDroid<')])
for f, n in (('clip_provider.xml', 'clipprovider'), ('gesture_data.xml', 'provider')):
    edit(src/'res/values'/f, [('>helium314.keyboard.' + n + '<', '>helium314.keyboard.gbdroid.' + n + '<')])
edit(here.parent/'HeliBoard-4.2/app/build.gradle.kts', [
('applicationId = "helium314.keyboard"', 'applicationId = "helium314.keyboard.gbdroid"'),
('listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")', 'listOf("arm64-v8a")'),
('versionName = "4.2"', 'versionName = "4.2-gbdroid2"'),
('versionCode = 4201', 'versionCode = 4202')])
shutil.copy(here/'GamepadNavigator.kt', k/'keyboard/GamepadNavigator.kt')
print('aplicado')
