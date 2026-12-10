package de.codespinne.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Die CodeSpinnen: komplett aus Code-Glyphen gezeichnete Spinnen, die ueber die
 * Webseite krabbeln. Koerper und Beine bestehen aus Zeichen wie / \ | < > { } ;
 * und werden pro Frame prozedural animiert (Laufzyklus, Atmung, Fressen).
 * Beim Crawlen "spinnt" die App weitere, kleinere Spinnen.
 */
public final class SpiderView extends View {

    private static final int NEON = 0xFF46F59B;
    private static final int NEON_DIM = 0xFF2C8F5F;
    private static final int MAGENTA = 0xFFFF4FA3;

    private static final String GLYPHS = "/\\|<>{}[]()=+;#*";
    /** Beinwinkel relativ zur Laufrichtung, von vorne nach hinten. */
    private static final float[] LEG_ANGLES = {0.58f, 1.10f, 1.72f, 2.20f};
    private static final float TAU = 6.2831855f;
    private static final int MAX_SPIDERS = 6;

    private final Random rnd = new Random();

    private final Paint legShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bodyFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bodyStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint eyePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fangPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tmpPath = new Path();

    private static final class Spider {
        float x;
        float y;
        float heading;
        float speed;
        float gait;
        float pulse;
        float scale = 1f;
        float targetX;
        float targetY;
        long nextTargetAt;
        long restUntil;
        boolean resting = true;
    }

    private static final class Mote {
        float x;
        float y;
        String glyph;
        float life;
        Spider target;
    }

    private final List<Spider> spiders = new ArrayList<>();
    private final List<Mote> motes = new ArrayList<>();

    private float timeSec;
    private float bottomExclusion;

    private boolean ready;
    private boolean attached;
    private boolean spidersVisible = true;
    private long lastFrameAt;

    private Spider dragging;
    private float dragOffsetX;
    private float dragOffsetY;

    public interface Listener {
        /** Wird gerufen, wenn der Nutzer eine Spinne mit dem Finger packt. */
        void onSpiderGrabbed();
    }

    private Listener listener;

    private int width;
    private int height;
    private float density;

    private final Runnable frameRunnable = new Runnable() {
        @Override
        public void run() {
            long now = SystemClock.uptimeMillis();
            float dt = lastFrameAt == 0L ? 0.016f : (now - lastFrameAt) / 1000f;
            if (dt > 0.06f) {
                dt = 0.06f;
            }
            if (dt < 0.001f) {
                dt = 0.001f;
            }
            lastFrameAt = now;
            step(dt);
            invalidate();
            if (attached && spidersVisible) {
                postOnAnimation(this);
            }
        }
    };

    public SpiderView(Context context) {
        super(context);
        init();
    }

    public SpiderView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public SpiderView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        density = getResources().getDisplayMetrics().density;

        legShadowPaint.setStyle(Paint.Style.STROKE);
        legShadowPaint.setStrokeWidth(dp(2.2f));
        legShadowPaint.setStrokeCap(Paint.Cap.ROUND);
        legShadowPaint.setColor(0x3D000000);

        glyphPaint.setTypeface(Typeface.MONOSPACE);
        glyphPaint.setTextAlign(Paint.Align.CENTER);

        bodyFill.setStyle(Paint.Style.FILL);
        bodyFill.setColor(0xF207120C);

        bodyStroke.setStyle(Paint.Style.STROKE);
        bodyStroke.setStrokeWidth(dp(1.5f));
        bodyStroke.setColor(NEON);

        eyePaint.setStyle(Paint.Style.FILL);

        strandPaint.setStyle(Paint.Style.STROKE);
        strandPaint.setStrokeWidth(dp(0.7f));

        dotPaint.setStyle(Paint.Style.FILL);

        haloPaint.setStyle(Paint.Style.FILL);
        haloPaint.setColor(0x1A46F59B);

        fangPaint.setStyle(Paint.Style.STROKE);
        fangPaint.setStrokeWidth(dp(1.5f));
        fangPaint.setStrokeCap(Paint.Cap.ROUND);
        fangPaint.setColor(0xFF46F59B);
    }

    private float dp(float value) {
        return value * density;
    }

    public int getSpiderCount() {
        return spiders.size();
    }

    public void setListener(Listener value) {
        listener = value;
    }

    /** Schaltet die Spinnen-Grafik an oder aus (die Jagd laeuft weiter). */
    public void setSpidersVisible(boolean visible) {
        if (spidersVisible == visible) {
            return;
        }
        spidersVisible = visible;
        dragging = null;
        removeCallbacks(frameRunnable);
        invalidate();
        if (visible && attached) {
            lastFrameAt = 0L;
            postOnAnimation(frameRunnable);
        }
    }

    public boolean areSpidersVisible() {
        return spidersVisible;
    }

    /**
     * Ziehen mit dem Finger: Ein Tipp in die Naehe einer Spinne greift sie,
     * Bewegung verschiebt sie, Loslassen laesst sie weiterkrabbeln. Alle
     * anderen Beruehrungen gehen ungefiltert an die WebView darunter.
     */
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!spidersVisible || !ready) {
            return false;
        }
        float touchX = event.getX();
        float touchY = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                Spider hit = null;
                float bestDistance = Float.MAX_VALUE;
                for (Spider spider : spiders) {
                    float reach = dp(64f) * spider.scale;
                    float distance = (float) Math.hypot(spider.x - touchX, spider.y - touchY);
                    if (distance < reach && distance < bestDistance) {
                        hit = spider;
                        bestDistance = distance;
                    }
                }
                if (hit == null) {
                    return false;
                }
                dragging = hit;
                dragOffsetX = hit.x - touchX;
                dragOffsetY = hit.y - touchY;
                spiders.remove(hit);
                spiders.add(hit);
                hit.resting = false;
                hit.restUntil = 0L;
                hit.speed = 0f;
                hit.pulse = Math.max(hit.pulse, 0.8f);
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (listener != null) {
                    listener.onSpiderGrabbed();
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (dragging == null) {
                    return false;
                }
                float nextX = touchX + dragOffsetX;
                float nextY = touchY + dragOffsetY;
                float dx = nextX - dragging.x;
                float dy = nextY - dragging.y;
                dragging.x = nextX;
                dragging.y = nextY;
                if (Math.hypot(dx, dy) > 0.6f) {
                    dragging.heading = (float) Math.atan2(dy, dx);
                    dragging.gait += 0.45f;
                }
                clampIntoBounds(dragging);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (dragging == null) {
                    return false;
                }
                Spider released = dragging;
                dragging = null;
                released.restUntil = SystemClock.uptimeMillis() + 650L;
                released.pulse = 1.1f;
                pickTarget(released);
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                invalidate();
                return true;
            }
            default:
                return dragging != null;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    public void setBottomExclusion(float px) {
        bottomExclusion = px;
        for (Spider spider : spiders) {
            clampIntoBounds(spider);
        }
    }

    public void setResting(boolean value) {
        for (Spider spider : spiders) {
            spider.resting = value;
            if (!value) {
                spider.restUntil = 0L;
                pickTarget(spider);
            }
        }
    }

    /** Laesst Daten-Glyphen zur naechsten Spinne fliegen (nach jedem Treffer). */
    public void feed() {
        if (spiders.isEmpty()) {
            return;
        }
        Spider target = spiders.get(rnd.nextInt(spiders.size()));
        target.restUntil = SystemClock.uptimeMillis() + 1500L;
        target.pulse = 1f;
        String pool = "01{}<>;/*+=#";
        int count = 6 + rnd.nextInt(4);
        for (int i = 0; i < count; i++) {
            Mote mote = new Mote();
            float angle = rnd.nextFloat() * TAU;
            float radius = dp(120) + rnd.nextFloat() * dp(150);
            mote.x = target.x + (float) Math.cos(angle) * radius;
            mote.y = target.y + (float) Math.sin(angle) * radius;
            mote.glyph = String.valueOf(pool.charAt(rnd.nextInt(pool.length())));
            mote.life = 1f;
            mote.target = target;
            motes.add(mote);
        }
    }

    public void celebrate() {
        for (Spider spider : spiders) {
            spider.pulse = 1.2f;
        }
    }

    /**
     * "Spinnt" eine weitere Spinne. Gibt false zurueck, wenn das Netz voll ist.
     */
    public boolean spawn() {
        if (!ready || spiders.size() >= MAX_SPIDERS) {
            return false;
        }
        Spider spider = new Spider();
        spider.scale = 0.72f + rnd.nextFloat() * 0.2f;
        spider.resting = false;
        spider.x = dp(40) + rnd.nextFloat() * Math.max(dp(40), width - dp(80));
        spider.y = dp(40) + rnd.nextFloat() * Math.max(dp(40),
                height - bottomExclusion - dp(80));
        spider.heading = rnd.nextFloat() * TAU;
        clampIntoBounds(spider);
        pickTarget(spider);
        spider.pulse = 1.4f;
        spiders.add(spider);
        return true;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        lastFrameAt = 0L;
        if (spidersVisible) {
            postOnAnimation(frameRunnable);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        removeCallbacks(frameRunnable);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        width = w;
        height = h;
        if (!ready && w > 0 && h > 0) {
            Spider first = new Spider();
            first.x = w * 0.5f;
            first.y = h * 0.42f;
            first.heading = rnd.nextFloat() * TAU;
            first.scale = 1.55f;
            spiders.add(first);
            pickTarget(first);
            ready = true;
        }
    }

    // ------------------------------------------------------------ Simulation

    private void clampIntoBounds(Spider spider) {
        float minX = dp(30) * spider.scale;
        float maxX = width - dp(30) * spider.scale;
        float minY = dp(30) * spider.scale;
        float maxY = height - bottomExclusion - dp(30) * spider.scale;
        if (maxY < minY + dp(20)) {
            maxY = minY + dp(20);
        }
        if (maxX < minX + dp(20)) {
            maxX = minX + dp(20);
        }
        if (spider.x < minX) {
            spider.x = minX;
        }
        if (spider.x > maxX) {
            spider.x = maxX;
        }
        if (spider.y < minY) {
            spider.y = minY;
        }
        if (spider.y > maxY) {
            spider.y = maxY;
        }
    }

    private void pickTarget(Spider spider) {
        if (width <= 0 || height <= 0) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        float minX = dp(32) * spider.scale;
        float maxX = Math.max(minX + dp(40), width - dp(32) * spider.scale);
        float minY = dp(32) * spider.scale;
        float maxY = Math.max(minY + dp(40), height - bottomExclusion - dp(34));
        for (int attempt = 0; attempt < 6; attempt++) {
            float tx = minX + rnd.nextFloat() * (maxX - minX);
            float ty = minY + rnd.nextFloat() * (maxY - minY);
            if (Math.hypot(tx - spider.x, ty - spider.y) > dp(90) || attempt == 5) {
                spider.targetX = tx;
                spider.targetY = ty;
                break;
            }
        }
        spider.nextTargetAt = now + 2400L + (long) (rnd.nextFloat() * 3600f);
        if (rnd.nextFloat() < 0.12f) {
            spider.restUntil = now + 900L + (long) (rnd.nextFloat() * 2200f);
        }
    }

    private void step(float dt) {
        if (!ready || !spidersVisible) {
            return;
        }
        timeSec += dt;
        updateMotes(dt);
        for (Spider spider : spiders) {
            stepSpider(spider, dt);
        }
    }

    private void stepSpider(Spider spider, float dt) {
        spider.pulse = Math.max(0f, spider.pulse - dt * 1.9f);

        long now = SystemClock.uptimeMillis();
        float scale = spider.scale;
        float minX = dp(28) * scale;
        float maxX = width - dp(28) * scale;
        float minY = dp(28) * scale;
        float maxY = height - bottomExclusion - dp(28) * scale;
        if (maxY < minY + dp(30)) {
            maxY = minY + dp(30);
        }

        boolean idle = spider.resting || now < spider.restUntil || spider.speed < dp(1);
        if (idle) {
            spider.speed += (0f - spider.speed) * Math.min(1f, dt * 4f);
            spider.gait += dt * (spider.resting ? 0.9f : 1.7f);
            return;
        }

        if (now > spider.nextTargetAt) {
            pickTarget(spider);
        }

        float dx = spider.targetX - spider.x;
        float dy = spider.targetY - spider.y;
        float dist = (float) Math.hypot(dx, dy);
        if (dist < dp(24) * scale || now > spider.nextTargetAt + 2600L) {
            pickTarget(spider);
            spider.speed += (0f - spider.speed) * Math.min(1f, dt * 3f);
            spider.gait += dt * 1.2f;
            return;
        }

        float want = (float) Math.atan2(dy, dx);
        float diff = normalizeAngle(want - spider.heading);
        float turn = Math.signum(diff) * Math.min(Math.abs(diff), dp(2.6f) * dt);
        spider.heading = normalizeAngle(spider.heading + turn);

        float align = Math.max(0.25f, (float) Math.cos(diff));
        float desired = dp(62) * align * scale;
        spider.speed += (desired - spider.speed) * Math.min(1f, dt * 2.4f);
        spider.x += (float) Math.cos(spider.heading) * spider.speed * dt;
        spider.y += (float) Math.sin(spider.heading) * spider.speed * dt;

        float walk = Math.max(0.15f, spider.speed / Math.max(1f, dp(24) * scale));
        spider.gait += dt * walk * 1.15f;

        boolean bounced = false;
        if (spider.x < minX) {
            spider.x = minX;
            spider.heading = normalizeAngle(spider.heading + (float) Math.PI * 0.55f);
            bounced = true;
        } else if (spider.x > maxX) {
            spider.x = maxX;
            spider.heading = normalizeAngle(spider.heading - (float) Math.PI * 0.55f);
            bounced = true;
        }
        if (spider.y < minY) {
            spider.y = minY;
            spider.heading = normalizeAngle(spider.heading + (float) Math.PI * 0.55f);
            bounced = true;
        } else if (spider.y > maxY) {
            spider.y = maxY;
            spider.heading = normalizeAngle(spider.heading - (float) Math.PI * 0.55f);
            bounced = true;
        }
        if (bounced) {
            pickTarget(spider);
        }
    }

    private void updateMotes(float dt) {
        if (motes.isEmpty()) {
            return;
        }
        Iterator<Mote> it = motes.iterator();
        while (it.hasNext()) {
            Mote mote = it.next();
            Spider target = mote.target;
            float tx = target == null ? width * 0.5f : target.x;
            float ty = target == null ? height * 0.5f : target.y;
            float dx = tx - mote.x;
            float dy = ty - mote.y;
            float dist = (float) Math.hypot(dx, dy);
            if (dist < dp(16) || mote.life <= 0f) {
                it.remove();
                if (target != null) {
                    target.pulse = Math.min(1.3f, target.pulse + 0.12f);
                }
                continue;
            }
            float stepLen = dp(240) * dt;
            mote.x += dx / dist * stepLen;
            mote.y += dy / dist * stepLen;
            mote.life -= dt * 0.55f;
        }
    }

    private static float normalizeAngle(float angle) {
        while (angle > Math.PI) {
            angle -= TAU;
        }
        while (angle < -Math.PI) {
            angle += TAU;
        }
        return angle;
    }

    // --------------------------------------------------------------- Zeichnen

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!spidersVisible || !ready || width <= 0 || height <= 0) {
            return;
        }
        for (Spider spider : spiders) {
            drawStrands(canvas, spider);
            drawLegs(canvas, spider);
            drawBody(canvas, spider);
        }
        drawMotes(canvas);
    }

    private void drawStrands(Canvas canvas, Spider spider) {
        float w = width;
        float h = height;
        float[][] anchors = new float[][]{
                {w * 0.05f, h * 0.10f},
                {w * 0.95f, h * 0.08f},
                {w * 0.04f, h * 0.60f}
        };
        float glow = Math.min(1f, spider.pulse);
        int alpha = (int) ((22 + 20 * glow) * (0.45f + 0.55f * spider.scale));
        strandPaint.setAlpha(alpha);
        strandPaint.setColor(NEON);
        for (int i = 0; i < anchors.length; i++) {
            float ax = anchors[i][0];
            float ay = anchors[i][1];
            float mx = (spider.x + ax) * 0.5f;
            float my = (spider.y + ay) * 0.5f;
            float sway = (float) Math.sin(timeSec * 0.55f + i) * dp(6);
            tmpPath.reset();
            tmpPath.moveTo(spider.x, spider.y);
            tmpPath.quadTo(mx + sway, my + dp(16), ax, ay);
            canvas.drawPath(tmpPath, strandPaint);
            dotPaint.setColor(0x5546F59B);
            canvas.drawCircle(ax, ay, dp(1.6f), dotPaint);
        }
    }

    private void drawLegs(Canvas canvas, Spider spider) {
        float fcos = (float) Math.cos(spider.heading);
        float fsin = (float) Math.sin(spider.heading);
        float scos = -fsin;
        float ssin = fcos;
        float scale = spider.scale;
        for (int i = 0; i < 8; i++) {
            int j = i % 4;
            float side = i < 4 ? -1f : 1f;
            float angle = spider.heading + side * LEG_ANGLES[j];
            float dirx = (float) Math.cos(angle);
            float diry = (float) Math.sin(angle);

            float along = (1.5f - j) * dp(5.2f) * scale;
            float lateral = side * dp(8.5f) * scale;
            float hipX = spider.x + fcos * along + scos * lateral;
            float hipY = spider.y + fsin * along + ssin * lateral;

            double phase = spider.gait * 5.6f + j * 1.22f + (side > 0f ? Math.PI : 0f);
            float step = (float) Math.sin(phase) * dp(10.5f) * scale;
            float lift = (float) Math.max(0f, Math.cos(phase)) * dp(6f) * scale;
            float legLen = dp(40f) * scale + lift * 0.42f;

            float footX = hipX + dirx * legLen + fcos * step;
            float footY = hipY + diry * legLen + fsin * step;

            float perpx = -diry * side;
            float perpy = dirx * side;
            float midX = (hipX + footX) * 0.5f;
            float midY = (hipY + footY) * 0.5f;
            float kneeX = midX + perpx * dp(13f) * scale + fcos * step * 0.3f;
            float kneeY = midY + perpy * dp(13f) * scale + fsin * step * 0.3f;

            tmpPath.reset();
            tmpPath.moveTo(hipX, hipY);
            tmpPath.lineTo(kneeX, kneeY);
            tmpPath.lineTo(footX, footY);
            canvas.drawPath(tmpPath, legShadowPaint);

            glyphChain(canvas, hipX, hipY, kneeX, kneeY, i * 3, true, scale);
            glyphChain(canvas, kneeX, kneeY, footX, footY, i * 3 + 2, false, scale);

            dotPaint.setColor(NEON);
            canvas.drawCircle(footX, footY, dp(1.7f) * scale, dotPaint);
            dotPaint.setColor(0x6646F59B);
            canvas.drawCircle(footX, footY, dp(3.4f) * scale, dotPaint);
        }
    }

    /** Zeichnet eine Beinstrecke als Kette von Code-Zeichen, passend gedreht. */
    private void glyphChain(Canvas canvas, float x1, float y1, float x2, float y2,
                            int seed, boolean nearBody, float scale) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float len = (float) Math.hypot(dx, dy);
        if (len < dp(4)) {
            return;
        }
        float degrees = (float) Math.toDegrees(Math.atan2(dy, dx));
        float fontSize = (nearBody ? dp(12.5f) : dp(11.5f)) * scale;
        int count = Math.max(2, Math.round(len / (dp(8.5f) * scale)));
        int timeShift = (int) (timeSec * 1.6f);
        glyphPaint.setTextSize(fontSize);
        glyphPaint.setColor(nearBody ? NEON_DIM : NEON);
        for (int k = 0; k < count; k++) {
            float t = (k + 0.5f) / count;
            float px = x1 + dx * t;
            float py = y1 + dy * t;
            int idx = Math.floorMod(seed + k * 5 + timeShift, GLYPHS.length());
            glyphPaint.setAlpha(nearBody ? 200 : 245);
            canvas.save();
            canvas.rotate(degrees, px, py);
            canvas.drawText(String.valueOf(GLYPHS.charAt(idx)), px, py + fontSize * 0.34f,
                    glyphPaint);
            canvas.restore();
        }
    }

    private void drawBody(Canvas canvas, Spider spider) {
        float scale = spider.scale;
        float fade = Math.min(1f, spider.pulse);
        canvas.drawCircle(spider.x, spider.y, dp(40f + 22f * fade) * scale, haloPaint);

        canvas.save();
        canvas.rotate((float) Math.toDegrees(spider.heading), spider.x, spider.y);

        float abdomenX = spider.x - dp(15) * scale;
        float abdomenY = spider.y;
        float abdomenRx = dp(19) * scale;
        float abdomenRy = dp(16) * scale;
        bodyFill.setColor(0xF207120C);
        canvas.drawOval(abdomenX - abdomenRx, abdomenY - abdomenRy,
                abdomenX + abdomenRx, abdomenY + abdomenRy, bodyFill);
        bodyStroke.setColor(NEON);
        bodyStroke.setAlpha(210);
        canvas.drawOval(abdomenX - abdomenRx, abdomenY - abdomenRy,
                abdomenX + abdomenRx, abdomenY + abdomenRy, bodyStroke);

        // rotierender "Code-Kranz" um den Hinterleib
        int ringShift = (int) (timeSec * 1.2f);
        float ringFont = dp(9.5f) * scale;
        glyphPaint.setTextSize(ringFont);
        for (int k = 0; k < 10; k++) {
            double a = timeSec * 0.55 + k * (TAU / 10.0);
            float px = abdomenX + (float) Math.cos(a) * dp(25) * scale;
            float py = abdomenY + (float) Math.sin(a) * dp(21) * scale;
            char c = GLYPHS.charAt(Math.floorMod(k * 3 + ringShift, GLYPHS.length()));
            glyphPaint.setColor(NEON);
            glyphPaint.setAlpha(90);
            canvas.drawText(String.valueOf(c), px, py + ringFont * 0.34f, glyphPaint);
        }

        float bodyFont = dp(10.5f) * scale;
        glyphPaint.setTextSize(bodyFont);
        glyphPaint.setColor(NEON);
        glyphPaint.setAlpha(200);
        canvas.drawText("</>", abdomenX, abdomenY + bodyFont * 0.36f, glyphPaint);

        float headRadius = dp(11.5f) * scale;
        bodyFill.setColor(0xFF0C1B13);
        canvas.drawCircle(spider.x, spider.y, headRadius, bodyFill);
        bodyStroke.setColor(NEON);
        bodyStroke.setAlpha(230);
        canvas.drawCircle(spider.x, spider.y, headRadius, bodyStroke);

        glyphPaint.setTextSize(dp(8f) * scale);
        glyphPaint.setAlpha(120);
        canvas.drawText("01", spider.x, spider.y + dp(3f) * scale, glyphPaint);

        // Facettenaugen (magenta)
        float eyeX = spider.x + dp(8f) * scale;
        float eyeOffset = dp(4.6f) * scale;
        eyePaint.setColor(0x55FF4FA3);
        canvas.drawCircle(eyeX, spider.y - eyeOffset, dp(4.6f) * scale, eyePaint);
        canvas.drawCircle(eyeX, spider.y + eyeOffset, dp(4.6f) * scale, eyePaint);
        eyePaint.setColor(MAGENTA);
        canvas.drawCircle(eyeX, spider.y - eyeOffset, dp(2.1f) * scale, eyePaint);
        canvas.drawCircle(eyeX, spider.y + eyeOffset, dp(2.1f) * scale, eyePaint);
        eyePaint.setColor(0xFFFFFFFF);
        canvas.drawCircle(eyeX + dp(0.6f) * scale, spider.y - eyeOffset - dp(0.6f) * scale,
                dp(0.7f) * scale, eyePaint);
        canvas.drawCircle(eyeX + dp(0.6f) * scale, spider.y + eyeOffset - dp(0.6f) * scale,
                dp(0.7f) * scale, eyePaint);

        // Giftklauen
        fangPaint.setAlpha(210);
        canvas.drawLine(spider.x + dp(10f) * scale, spider.y - dp(3f) * scale,
                spider.x + dp(16f) * scale, spider.y - dp(6f) * scale, fangPaint);
        canvas.drawLine(spider.x + dp(10f) * scale, spider.y + dp(3f) * scale,
                spider.x + dp(16f) * scale, spider.y + dp(6f) * scale, fangPaint);

        canvas.restore();

        // Puls-Ring beim Fressen
        if (spider.pulse > 0.03f) {
            dotPaint.setColor(0x6646F59B);
            dotPaint.setStyle(Paint.Style.STROKE);
            dotPaint.setStrokeWidth(dp(1.5f) * scale);
            float radius = dp(20f + 46f * (1f - spider.pulse)) * scale;
            canvas.drawCircle(spider.x, spider.y, radius, dotPaint);
            dotPaint.setStyle(Paint.Style.FILL);
        }
    }

    private void drawMotes(Canvas canvas) {
        if (motes.isEmpty()) {
            return;
        }
        glyphPaint.setTextSize(dp(11f));
        glyphPaint.setColor(NEON);
        for (Mote mote : motes) {
            glyphPaint.setAlpha((int) (220 * Math.min(1f, mote.life)));
            canvas.drawText(mote.glyph, mote.x, mote.y + dp(3.5f), glyphPaint);
        }
    }
}
