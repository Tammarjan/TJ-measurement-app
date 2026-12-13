package com.tj.measurement;

import android.Manifest;
import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.hardware.*;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import org.json.*;
import java.util.*;

public class MainActivity extends Activity implements SensorEventListener {
    private static final int BLUE=0xff1468d4, DARK=0xff17283c, MUTED=0xff52677c;
    private final ArrayList<double[]> points=new ArrayList<>(), corners=new ArrayList<>();
    private SensorManager sm;
    private Sensor accel,mag,step;
    private boolean tracking=false, finished=false, boundary=true, compass=true, headingReady=false, usingStep=false, high=false;
    private float[] gravity, field;
    private double heading=0, legHeading=0, stride=.70, walked=0, x=0,y=0, baseline=9.81;
    private long lastStep=0, startTime=0, lastHeading=0;
    private int steps=0, magAccuracy=SensorManager.SENSOR_STATUS_UNRELIABLE;
    private String source="Not started";
    private TextView summary,status,info,headingText;
    private Button start,corner,finish,mode,dir;
    private Plot plot;
    private LinearLayout root;
    private android.content.SharedPreferences prefs;
    private final Locale locale=Locale.US;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(0xfff3f7fc); getWindow().setNavigationBarColor(0xfff3f7fc);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        prefs=getSharedPreferences("tj",MODE_PRIVATE);
        stride=prefs.getFloat("stride",.70f);
        sm=(SensorManager)getSystemService(SENSOR_SERVICE);
        accel=sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        mag=sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
        step=sm.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR);
        ScrollView scroll=new ScrollView(this);
        root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(18),dp(14),dp(18),dp(22)); root.setBackgroundColor(0xfff3f7fc);
        scroll.addView(root); setContentView(scroll);
        if(Build.VERSION.SDK_INT>=35) scroll.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(i.left,i.top,i.right,i.bottom); return insets;
        });
        label("TJ MEASUREMENT",13,BLUE,true);
        label("Measure by walking",28,DARK,true);
        label("OFFLINE  /  No GPS, mobile data or Wi-Fi",13,MUTED,false);
        mode=button("Mode: Land / room boundary",()->{
            if(steps>0||tracking||finished){toast("Reset before changing measurement mode.");return;}
            boundary=!boundary; refresh();
        });
        dir=button("Direction: compass locked per leg",()->{
            if(tracking){toast("Pause first.");return;}
            compass=!compass; refresh();
        });
        headingText=label("",14,MUTED,false);
        button("Set manual angle / turn",()->{
            if(tracking||finished){toast("Pause or reset first.");return;}
            compass=false;
            numberDialog("Next leg bearing (degrees)","0 = up, 90 = right, 180 = down, 270 = left",legHeading,0,359.999,v->{legHeading=v;refresh();});
        });
        summary=label("",19,DARK,true);
        plot=new Plot(); root.addView(plot,new LinearLayout.LayoutParams(-1,dp(250)));
        status=label("",14,BLUE,true);
        start=button("Start walking",()->{if(tracking)pause();else begin();});
        corner=button("Mark corner + pause",()->{
            if(finished||!boundary||steps==0)return;
            pause(); addCorner(); refresh();
            toast("Corner marked. Turn, then resume.");
        });
        finish=button("Finish measurement",()->{
            if(steps==0||finished)return;
            pause(); if(boundary)addCorner(); finished=true; refresh();
        });
        rowButtons("Calibrate step length",()->calibrate(),"New / reset",()->new AlertDialog.Builder(this).setMessage("Clear current measurement? Saved records are kept.").setNegativeButton("Cancel",null).setPositiveButton("Reset",(d,w)->reset()).show());
        rowButtons("Save result",()->save(),"Saved records",()->history());
        button("Copy measurement report",()->{
            if(steps==0){toast("No measurement yet.");return;}
            ((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("TJ Measurement",report()));toast("Report copied");
        });
        info=label("",14,MUTED,false);
        label("How to measure",18,DARK,true);
        label("Calibrate with a known straight distance. Hold the phone flat with its top pointing along the direction you walk. For land or rooms, walk each straight edge, tap Mark corner, turn, then resume. In manual angle mode enter each new bearing. Walk back to the exact starting point before finishing. Keep the app open. Estimates only; not for legal surveys.",14,MUTED,false);
        reset();
        if(Build.VERSION.SDK_INT>=29 && step!=null && checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.ACTIVITY_RECOGNITION},7);
    }
    private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private TextView label(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(null,Typeface.BOLD);
        t.setPadding(0,dp(7),0,dp(7));root.addView(t,new LinearLayout.LayoutParams(-1,-2));return t;
    }
    private Button makeButton(String s,Runnable action){Button b=new Button(this);b.setAllCaps(false);b.setText(s);b.setTextColor(Color.WHITE);b.setTextSize(14);android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(BLUE);bg.setCornerRadius(dp(12));b.setBackground(bg);b.setPadding(dp(8),dp(8),dp(8),dp(8));b.setOnClickListener(v->action.run());return b;}
    private Button button(String s,Runnable action){Button b=makeButton(s,action);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(49));p.setMargins(0,dp(4),0,dp(4));root.addView(b,p);return b;}
    private void rowButtons(String a,Runnable ar,String b,Runnable br){LinearLayout row=new LinearLayout(this);for(Button bt:new Button[]{makeButton(a,ar),makeButton(b,br)}){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(52),1);p.setMargins(dp(3),dp(4),dp(3),dp(4));row.addView(bt,p);}root.addView(row);}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private interface Num {void set(double n);}
    private void numberDialog(String title,String message,double initial,double min,double max,Num cb){
        EditText e=new EditText(this);e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);e.setText(String.format(locale,"%.3f",initial));e.selectAll();
        AlertDialog d=new AlertDialog.Builder(this).setTitle(title).setMessage(message).setView(e).setNegativeButton("Cancel",null).setPositiveButton("Apply",null).create();
        d.setOnShowListener(v->d.getButton(-1).setOnClickListener(w->{try{double n=Double.parseDouble(e.getText().toString().trim());if(!Double.isFinite(n)||n<min||n>max)throw new Exception();cb.set(n);d.dismiss();}catch(Exception ex){e.setError("Enter "+min+" to "+max);}}));d.show();
    }
    private void calibrate(){
        if(tracking){toast("Pause before calibration.");return;}
        String[] opts={"Enter known metres per step","Use current straight test: "+steps+" steps"};
        new AlertDialog.Builder(this).setTitle("Step calibration").setItems(opts,(d,w)->{
            if(w==0)numberDialog("Metres per step","Typical walking step is about 0.5–0.9 m. Measure yours.",stride,.15,1.8,this::applyStride);
            else if(steps<5)toast("Walk a known straight distance for at least 5 steps first.");
            else numberDialog("Actual test distance (m)","Enter measured tape distance for "+steps+" steps.",walked,.75,10000,v->{double n=v/steps;if(n<.15||n>1.8){toast("Implausible step length; calibration unchanged.");return;}applyStride(n);});
        }).show();
    }
    private void applyStride(double n){
        double factor=n/stride;stride=n;prefs.edit().putFloat("stride",(float)n).apply();
        for(double[] p:points){p[0]*=factor;p[1]*=factor;}
        for(double[] p:corners){p[0]*=factor;p[1]*=factor;}
        x*=factor;y*=factor;walked*=factor;refresh();
    }
    private void reset(){
        tracking=false;finished=false;steps=0;walked=x=y=0;legHeading=0;lastStep=0;high=false;source="Not started";
        points.clear();corners.clear();points.add(new double[]{0,0});corners.add(new double[]{0,0});refresh();
    }
    private void begin(){
        if(finished){toast("Reset for a new measurement.");return;}
        if(boundary && compass && (!headingReady || SystemClock.elapsedRealtime()-lastHeading>2000)){
            toast("Compass unavailable. Use manual angle mode.");return;
        }
        if(!usingStep && accel==null){toast("No usable motion sensor.");return;}
        if(boundary && steps>0)addCorner();
        if(boundary && compass)legHeading=heading;
        tracking=true;startTime=SystemClock.elapsedRealtimeNanos();lastStep=0;high=false;
        source=usingStep?"Android step detector":"Accelerometer estimate";refresh();
    }
    private void pause(){tracking=false;high=false;refresh();}
    private void addCorner(){double[] p=corners.get(corners.size()-1);if(Math.hypot(p[0]-x,p[1]-y)>.0001)corners.add(new double[]{x,y});}
    @Override protected void onResume(){super.onResume();register();}
    @Override protected void onPause(){if(tracking)pause();sm.unregisterListener(this);headingReady=false;gravity=null;field=null;super.onPause();}
    private void register(){
        sm.unregisterListener(this);
        if(accel!=null)sm.registerListener(this,accel,SensorManager.SENSOR_DELAY_GAME);
        if(mag!=null)sm.registerListener(this,mag,SensorManager.SENSOR_DELAY_UI);
        usingStep=false;
        if(step!=null&&(Build.VERSION.SDK_INT<29||checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION)==PackageManager.PERMISSION_GRANTED)){
            try{usingStep=sm.registerListener(this,step,SensorManager.SENSOR_DELAY_FASTEST);}catch(SecurityException ignored){}
        }
        refresh();
    }
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==7)register();}
    private float[] smooth(float[] old,float[] now){if(old==null)return now.clone();for(int i=0;i<3;i++)old[i]=.85f*old[i]+.15f*now[i];return old;}
    @Override public void onSensorChanged(SensorEvent e){
        int t=e.sensor.getType();
        if(t==Sensor.TYPE_ACCELEROMETER){
            gravity=smooth(gravity,e.values);
            double a=Math.sqrt(e.values[0]*e.values[0]+e.values[1]*e.values[1]+e.values[2]*e.values[2]);
            baseline=.97*baseline+.03*a;
            if(!usingStep && tracking && e.timestamp>=startTime){
                double delta=a-baseline;
                if(!high&&delta>1.25){high=true;if(lastStep==0||e.timestamp-lastStep>300000000L)takeStep(e.timestamp);}
                if(delta<.25)high=false;
            }
        }else if(t==Sensor.TYPE_MAGNETIC_FIELD){field=smooth(field,e.values);magAccuracy=e.accuracy;}
        else if(t==Sensor.TYPE_STEP_DETECTOR){if(tracking&&e.timestamp>=startTime&&(lastStep==0||e.timestamp-lastStep>200000000L))takeStep(e.timestamp);return;}
        if(gravity!=null&&field!=null){
            float[] r=new float[9],o=new float[3];
            if(SensorManager.getRotationMatrix(r,null,gravity,field)){
                SensorManager.getOrientation(r,o);
                heading=(Math.toDegrees(o[0])+360)%360;
                headingReady=Math.abs(o[1])<Math.PI/3 && Math.abs(o[2])<Math.PI/3;
                lastHeading=SystemClock.elapsedRealtime();
            } else headingReady=false;
        }
        if(t==Sensor.TYPE_MAGNETIC_FIELD)updateHeading();
    }
    @Override public void onAccuracyChanged(Sensor s,int a){if(s.getType()==Sensor.TYPE_MAGNETIC_FIELD)magAccuracy=a;}
    private void takeStep(long time){
        lastStep=time;steps++;walked+=stride;
        double angle=Math.toRadians(boundary?legHeading:0);
        x+=Math.sin(angle)*stride;y+=Math.cos(angle)*stride;
        points.add(new double[]{x,y});refresh();
    }
    private ArrayList<double[]> polygon(){ArrayList<double[]> p=new ArrayList<>(corners);double[] end=p.get(p.size()-1);if(Math.hypot(end[0]-x,end[1]-y)>.0001)p.add(new double[]{x,y});return p;}
    private double area(){ArrayList<double[]> p=polygon();if(p.size()<3)return 0;double sum=0;for(int i=0;i<p.size();i++){double[] a=p.get(i),b=p.get((i+1)%p.size());sum+=a[0]*b[1]-b[0]*a[1];}return Math.abs(sum)*.5;}
    private String f(double n){return String.format(locale,"%,.2f",n);}
    private String report(){
        String s="TJ Measurement | "+(boundary?"Boundary":"Distance")+" | "+(finished?"Finished":"Draft")+"\nSteps: "+steps+"\nStep length: "+f(stride)+" m\nWalked: "+f(walked)+" m / "+f(walked/.3048)+" ft / "+f(walked/1000)+" km";
        if(boundary){double a=area(),gap=Math.hypot(x,y);s+="\nEstimated area: "+f(a)+" m² / "+f(a/(.3048*.3048))+" ft²\n"+f(a/4046.8564224)+" acres / "+f(a/10000)+" ha\nStart/end gap: "+f(gap)+" m\nWalked + closing gap: "+f(walked+gap)+" m";}
        return s+"\nStep source: "+source+"\nApproximate; not for legal survey.";
    }
    private void updateHeading(){
        if(headingText==null)return;
        headingText.setText("Bearing: "+(headingReady?String.format(locale,"%.0f°",heading):"unavailable")+"  |  Locked: "+String.format(locale,"%.0f°",legHeading)+"\n"+(magAccuracy<=0?"Compass quality low/unknown; prefer manual angles.":"Keep phone flat and away from metal."));
    }
    private void refresh(){
        if(summary==null||plot==null||info==null)return;
        mode.setText(boundary?"Mode: Land / room boundary":"Mode: Straight distance");
        dir.setText(compass?"Direction: compass locked per leg":"Direction: manual angle");
        start.setText(finished?"Finished — reset to restart":tracking?"Pause walking":steps==0?"Start walking":"Resume walking");
        start.setEnabled(!finished);corner.setEnabled(boundary&&steps>0&&!finished);finish.setEnabled(steps>0&&!finished);
        summary.setText(f(walked)+" m    |    "+f(walked/.3048)+" ft\n"+steps+" steps"+(boundary?"\n"+f(area())+" m²  |  "+f(area()/(.3048*.3048))+" ft²\n"+f(area()/4046.8564224)+" acres":""));
        status.setText((tracking?"RECORDING":finished?"FINISHED":"PAUSED")+"  •  "+(usingStep?"Step detector":"Accelerometer"));
        info.setText("Step length "+f(stride)+" m  •  "+(prefs.contains("stride")?"calibrated setting":"default; calibrate first")+(boundary?"\nCorners: "+corners.size()+"  |  Closure gap: "+f(Math.hypot(x,y))+" m\nArea assumes straight edges and a closing line. Large closure gap or crossing edges makes it unreliable.":"\nDistance is walked length, not displacement.")+"\nSensor availability: accel "+(accel!=null?"yes":"no")+", compass "+(mag!=null?"yes":"no")+", step "+(step!=null?"yes":"no"));
        updateHeading();plot.invalidate();
    }
    private void save(){
        if(steps==0){toast("Nothing to save.");return;}
        pause();EditText e=new EditText(this);e.setSingleLine();e.setHint("Field or room name");
        new AlertDialog.Builder(this).setTitle("Save locally").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{
            try{JSONArray a=new JSONArray(prefs.getString("records","[]"));JSONObject item=new JSONObject();
                String name=e.getText().toString().trim();item.put("name",name.isEmpty()?"Measurement":name);item.put("date",new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",locale).format(new Date()));item.put("report",report());
                JSONArray path=new JSONArray();for(double[] p:points){JSONArray pair=new JSONArray();pair.put(p[0]);pair.put(p[1]);path.put(pair);}item.put("path",path);
                a.put(item);prefs.edit().putString("records",a.toString()).apply();toast("Saved on device");
            }catch(Exception ex){toast("Could not save");}
        }).show();
    }
    private void history(){
        try{JSONArray a=new JSONArray(prefs.getString("records","[]"));if(a.length()==0){toast("No saved records.");return;}String[] labels=new String[a.length()];for(int i=0;i<a.length();i++){JSONObject o=a.getJSONObject(a.length()-1-i);labels[i]=o.getString("name")+" — "+o.getString("date");}
            new AlertDialog.Builder(this).setTitle("Saved measurements").setItems(labels,(d,w)->{try{JSONObject o=a.getJSONObject(a.length()-1-w);String s=o.getString("report");new AlertDialog.Builder(this).setTitle(o.getString("name")).setMessage(s).setPositiveButton("Close",null).setNeutralButton("Copy",(dd,ww)->((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("TJ Measurement",s))).show();}catch(Exception ex){toast("Record unavailable");}}).show();
        }catch(Exception e){toast("Could not read records");}
    }
    private class Plot extends View {
        Paint p=new Paint(3);
        Plot(){super(MainActivity.this);}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);float w=getWidth(),h=getHeight();p.setColor(Color.WHITE);p.setStyle(Paint.Style.FILL);c.drawRoundRect(0,0,w,h,dp(14),dp(14),p);
            double minX=0,maxX=0,minY=0,maxY=0;for(double[] q:points){minX=Math.min(minX,q[0]);maxX=Math.max(maxX,q[0]);minY=Math.min(minY,q[1]);maxY=Math.max(maxY,q[1]);}
            double scale=Math.min((w-dp(55))/Math.max(2,maxX-minX),(h-dp(65))/Math.max(2,maxY-minY));
            float ox=(float)(w/2-(minX+maxX)*scale/2),oy=(float)(h/2+(minY+maxY)*scale/2);
            p.setColor(0xffe5edf5);p.setStrokeWidth(1);for(int i=dp(20);i<w;i+=dp(24))c.drawLine(i,0,i,h,p);for(int j=dp(20);j<h;j+=dp(24))c.drawLine(0,j,w,j,p);
            ArrayList<double[]> poly=polygon();
            if(boundary&&poly.size()>=3){Path fill=new Path();for(int i=0;i<poly.size();i++){double[] q=poly.get(i);float a=(float)(ox+q[0]*scale),b=(float)(oy-q[1]*scale);if(i==0)fill.moveTo(a,b);else fill.lineTo(a,b);}fill.close();p.setColor(0x251468d4);c.drawPath(fill,p);}
            p.setStrokeWidth(dp(3));p.setColor(BLUE);for(int i=1;i<points.size();i++){double[] a=points.get(i-1),b=points.get(i);c.drawLine((float)(ox+a[0]*scale),(float)(oy-a[1]*scale),(float)(ox+b[0]*scale),(float)(oy-b[1]*scale),p);}
            if(boundary&&poly.size()>=3){p.setColor(0xffda8b24);p.setPathEffect(new DashPathEffect(new float[]{dp(6),dp(5)},0));c.drawLine(ox,oy,(float)(ox+x*scale),(float)(oy-y*scale),p);p.setPathEffect(null);}
            p.setColor(0xff16986f);c.drawCircle(ox,oy,dp(6),p);
            p.setColor(DARK);for(int i=1;i<corners.size();i++){double[] q=corners.get(i);c.drawCircle((float)(ox+q[0]*scale),(float)(oy-q[1]*scale),dp(4),p);}
            p.setColor(BLUE);c.drawCircle((float)(ox+x*scale),(float)(oy-y*scale),dp(5),p);
            p.setColor(MUTED);p.setTextSize(dp(12));c.drawText("LOCAL SKETCH  •  NOT A GPS MAP",dp(12),dp(20),p);c.drawText("Green: start  /  Blue: current  /  Orange: closure",dp(12),h-dp(10),p);
        }
    }
}
