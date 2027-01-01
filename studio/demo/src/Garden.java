package tr.revanss.garden;

import android.app.Activity;
import android.graphics.*;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.*;
import java.util.Random;

public final class Garden extends Activity {
    private int level = 1, moves, remaining, hint = -1;
    private final int[] history = new int[256];

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state == null) restart();
        else {
            level = state.getInt("level");
            moves = state.getInt("moves");
            remaining = state.getInt("remaining");
            System.arraycopy(state.getIntArray("history"), 0, history, 0, history.length);
        }
        setContentView(new Sky());
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("moves", moves);
        out.putInt("level", level);
        out.putInt("remaining", remaining);
        out.putIntArray("history", history);
    }

    // Each bit represents a press left in one known solution. Applying
    // the same press twice cancels it, so a hint exists after any move.
    private void restart() {
        moves = 0;
        hint = -1;
        remaining = 0x8001;
        if (level == 1) return;
        Random random = new Random(1741L * level);
        do {
            remaining = 0;
            while (Integer.bitCount(remaining) < Math.min(9, level+1))
                remaining |= 1 << random.nextInt(16);
        } while (dark() == 0);
    }

    private int dark() {
        int b = remaining;
        return 0xffff & (b ^ ((b & 0x7777)<<1) ^ ((b & 0xeeee)>>>1) ^ (b<<4) ^ (b>>>4));
    }

    private final class Sky extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path star = new Path();
        private final Typeface bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD);
        private float scale, left, top;
        private int touched = -1;
        private long pressedAt;

        Sky() {
            super(Garden.this);
            p.setTextAlign(Paint.Align.CENTER);
            star.moveTo(0,-23);
            star.quadTo(3,-4,20,0);
            star.quadTo(3,4,0,23);
            star.quadTo(-3,4,-20,0);
            star.quadTo(-3,-4,0,-23);
            star.close();
            setOnApplyWindowInsetsListener((v,w) -> {
                setPadding(w.getSystemWindowInsetLeft(),w.getSystemWindowInsetTop(),
                    w.getSystemWindowInsetRight(),w.getSystemWindowInsetBottom());
                return w;
            });
        }

        private void text(Canvas c, String s, float x, float y, int color, int size, int max) {
            p.setColor(color);
            p.setTypeface(size==15 ? Typeface.DEFAULT : bold);
            p.setTextSize(size);
            if (p.measureText(s)>max) p.setTextSize(size*max/p.measureText(s));
            c.drawText(s,x,y,p);
        }

        private void button(Canvas c,int id,float x,int fill,int ink) {
            p.setColor(fill);
            c.drawRoundRect(x-53,557,x+53,612,18,18,p);
            text(c,getString(id),x,590,ink,16,92);
        }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            int w=getWidth()-getPaddingLeft()-getPaddingRight();
            int h=getHeight()-getPaddingTop()-getPaddingBottom();
            if (w<=0 || h<=0) return;
            scale=Math.min(w/390f,h/655f);
            left=getPaddingLeft()+(w-scale*390)/2;
            top=getPaddingTop()+(h-scale*655)/2;
            p.setShader(new LinearGradient(0,0,0,getHeight(),0xff172c4e,0xff080f24,Shader.TileMode.CLAMP));
            c.drawPaint(p);
            p.setShader(null);
            Random r=new Random(78);
            for (int i=0;i<160;i++) {
                p.setColor(i%4==0 ? 0x888fc7ef : 0x408fc7ef);
                c.drawCircle(r.nextFloat()*getWidth(),r.nextFloat()*getHeight(),scale*(.3f+r.nextFloat()),p);
            }
            c.save();
            c.translate(left,top);
            c.scale(scale,scale);
            int dark=dark();
            int teal=0xff7ee4ce, gold=0xffffd475, ink=0xff10273d, white=0xfff1f6ff;
            text(c,getString(R.string.level,level),81,37,teal,16,120);
            text(c,getString(R.string.moves,moves),300,37,teal,16,140);
            text(c,getString(R.string.title),195,95,white,38,350);
            text(c,getString(dark==0 ? R.string.won : R.string.goal),195,134,gold,21,350);
            text(c,getString(hint>=0 ? R.string.follow : R.string.rule),195,160,0xffb5cce5,15,344);
            float time=(SystemClock.uptimeMillis()-pressedAt)/320f;
            for (int i=0;i<16;i++) {
                c.save();
                c.translate(66+86*(i%4),232+86*(i/4));
                boolean lit=(dark & (1<<i))==0;
                p.setColor(i==hint ? teal : lit ? 0xff344365 : 0xff1c2b45);
                c.drawRoundRect(-39,-39,39,39,19,19,p);
                if (i==touched && time<1) {
                    float v=1+.34f*(float)Math.sin(time*Math.PI);
                    c.scale(v,v);
                    postInvalidateOnAnimation();
                }
                if (lit) {
                    p.setColor(0x19ffcb77);
                    c.drawCircle(0,0,30,p);
                    p.setColor(i==hint?ink:gold);
                    c.drawPath(star,p);
                    c.translate(15,-15);
                    c.scale(.26f,.26f);
                    c.drawPath(star,p);
                } else {
                    p.setColor(i==hint?ink:0xff6884aa);
                    c.scale(.66f,.66f);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(2.4f);
                    c.drawPath(star,p);
                    p.setStyle(Paint.Style.FILL);
                }
                c.restore();
            }
            button(c,R.string.reset,80,0xff21365a,white);
            button(c,R.string.undo,195,0xff21365a,moves>0?white:0xff8296b6);
            button(c,dark==0?R.string.next_level:R.string.hint,310,dark==0?gold:teal,ink);
            c.restore();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked()!=MotionEvent.ACTION_UP || scale<=0) return true;
            float x=(e.getX()-left)/scale, y=(e.getY()-top)/scale;
            if (x>=23 && x<367 && y>=189 && y<533 && dark()!=0) {
                touched=(int)((x-23)/86)+4*(int)((y-189)/86);
                pressedAt=SystemClock.uptimeMillis();
                history[moves%history.length]=touched;
                moves++;
                remaining ^= 1 << touched;
                hint=-1;
            } else if (y>=557 && y<=612) {
                if (Math.abs(x-80)<=53) restart();
                if (Math.abs(x-195)<=53 && moves>0) {
                    int slot=(moves-1)%history.length;
                    if (history[slot]>=0) {
                        remaining ^= 1 << history[slot];
                        history[slot]=-1;
                        moves--;
                        hint=-1;
                    }
                }
                if (Math.abs(x-310)<=53) {
                    if (dark()==0) { level++; restart(); }
                    else hint=Integer.numberOfTrailingZeros(remaining);
                }
            }
            invalidate();
            return true;
        }
    }
}
