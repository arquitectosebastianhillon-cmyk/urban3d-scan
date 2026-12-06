package co.urban3d.scan;
import android.app.Activity;import android.content.res.ColorStateList;import android.graphics.Color;import android.graphics.Typeface;import android.graphics.drawable.GradientDrawable;import android.view.*;import android.widget.*;
final class Ui {
 static final int BG=0xff111315,CARD=0xff23272a,MINT=0xff45e3aa,WHITE=0xfff4f5f6,MUTED=0xffaeb5ba,AMBER=0xfff4b942;
 static int dp(Activity a,float n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
 static GradientDrawable bg(int color,int radius,Activity a){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(a,radius));return d;}
 static TextView text(Activity a,String s,int size,int color,boolean bold){TextView v=new TextView(a);v.setText(s);v.setTextSize(size);v.setTextColor(color);if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;}
 static Button button(Activity a,String s,boolean primary,Runnable action){Button b=new Button(a);b.setAllCaps(false);b.setText(s);b.setTextSize(16);b.setTextColor(primary?BG:WHITE);b.setBackground(bg(primary?MINT:CARD,14,a));b.setMinHeight(dp(a,52));b.setPadding(dp(a,12),dp(a,8),dp(a,12),dp(a,8));b.setOnClickListener(v->action.run());return b;}
 static void add(Activity a,LinearLayout l,View v){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,0,0,dp(a,12));l.addView(v,p);}
 static LinearLayout column(Activity a){LinearLayout l=new LinearLayout(a);l.setOrientation(LinearLayout.VERTICAL);return l;}
 static void bars(Activity a){a.getWindow().setStatusBarColor(BG);a.getWindow().setNavigationBarColor(BG);a.getWindow().getDecorView().setSystemUiVisibility(0);}
}