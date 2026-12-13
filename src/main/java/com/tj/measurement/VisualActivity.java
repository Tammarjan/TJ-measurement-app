package com.tj.measurement;

import android.Manifest;
import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.*;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import org.opencv.android.OpenCVLoader;
import org.opencv.core.*;
import org.opencv.imgproc.Imgproc;
import org.opencv.video.Video;
import java.util.*;

/** Ground-facing visual odometry. No step counting or accelerometer integration. */
@SuppressWarnings("deprecation")
public class VisualActivity extends Activity implements SensorEventListener, SurfaceHolder.Callback, Camera.PreviewCallback {
    private Camera cam; private SurfaceView surface; private SensorManager sm; private Sensor gs;
    private boolean cv,active,finished,lost,ready,areaMode=false,surfaceReady;
    private int width,height,orientation,good,frames,misses;
    private double fx,fy,initialHeight=1.0,anchorH=1,liveH=1,ax,ay,yaw,x,y,liveYaw;
    private double[] up,anchorUp; private long gravityTime,lastFrame;
    private Mat anchor; private Point[] anchorFeatures;
    private final ArrayList<double[]> corners=new ArrayList<>();
    private TextView result,status,details; private Button start,mode; private Sketch sketch;
    private String reason="Aim rear camera at textured, level ground.";
    private LinearLayout root; private final int BLUE=0xff1768c8;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(0xfff4f7fb);getWindow().setNavigationBarColor(0xfff4f7fb);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        initialHeight=getPreferences(0).getFloat("height",1f);
        sm=(SensorManager)getSystemService(SENSOR_SERVICE);gs=sm.getDefaultSensor(Sensor.TYPE_GRAVITY);if(gs==null)gs=sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        try{cv=OpenCVLoader.initLocal();}catch(Throwable e){cv=false;}
        ScrollView scroll=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(16),dp(10),dp(16),dp(20));root.setBackgroundColor(0xfff4f7fb);scroll.addView(root);setContentView(scroll);
        if(Build.VERSION.SDK_INT>=35)scroll.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars());v.setPadding(a.left,a.top,a.right,a.bottom);return i;});
        text("TJ MEASUREMENT  /  V2",13,true);text("Horizontal motion",27,true);text("Camera + gravity  •  Offline  •  No steps",14,false);
        mode=button("Mode: Distance",()->{if(active||finished||lost||Math.hypot(x,y)>.00001||corners.size()>1){toast("Reset first.");return;}areaMode=!areaMode;refresh();});
        surface=new SurfaceView(this);root.addView(surface,new LinearLayout.LayoutParams(-1,dp(220)));surface.getHolder().addCallback(this);
        status=text("",15,true);result=text("",24,true);details=text("",13,false);
        sketch=new Sketch();root.addView(sketch,new LinearLayout.LayoutParams(-1,dp(170)));
        start=button("Start",()->{if(active)pause();else begin();});
        button("Mark corner",()->{if(!active||!ready||!areaMode){toast("Use boundary mode with good tracking.");return;}mark();refresh();});
        button("Finish",()->{if(lost||!ready||!active){toast("Finish while tracking is valid. Reset if tracking was lost.");return;}if(areaMode)mark();pause();finished=true;refresh();});
        button("Set camera height (metres)",()->heightDialog());
        button("Copy result / report",()->{String s=report();((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("TJ Measurement V2",s));toast("Copied");});
        button("Reset measurement",()->reset());
        text("Before start: measure the lens-to-ground height with a tape. Hold phone screen facing sky, camera facing ground. Use textured, flat, stationary ground in good light. Move slowly; keep the camera near level. Mark every straight boundary corner and return to the start. If tracking is lost, reset; the app never guesses missing distance. Estimates only, not certified surveys.",14,false);
        reset();
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.CAMERA},10);
    }
    private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private TextView text(String s,int size,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(0xff17283c);t.setPadding(0,dp(5),0,dp(5));if(bold)t.setTypeface(null,android.graphics.Typeface.BOLD);root.addView(t);return t;}
    private Button button(String s,Runnable cb){Button b=new Button(this);b.setAllCaps(false);b.setText(s);b.setOnClickListener(v->cb.run());root.addView(b,new LinearLayout.LayoutParams(-1,dp(48)));return b;}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private void heightDialog(){
        if(active||finished||lost||Math.hypot(x,y)>.00001||corners.size()>1){toast("Reset before changing scale.");return;}
        EditText e=new EditText(this);e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);e.setText(String.valueOf(initialHeight));
        new AlertDialog.Builder(this).setTitle("Measured lens height in metres").setMessage("Use a ruler or tape. Height sets the metric scale.").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Apply",(d,w)->{try{double h=Double.parseDouble(e.getText().toString());if(!Double.isFinite(h)||h<.15||h>2.5)throw new Exception();initialHeight=h;getPreferences(0).edit().putFloat("height",(float)h).apply();reset();}catch(Exception ex){toast("Enter 0.15 to 2.50 m");}}).show();
    }
    @Override protected void onResume(){super.onResume();if(gs!=null)sm.registerListener(this,gs,SensorManager.SENSOR_DELAY_GAME);if(surfaceReady)openCamera();}
    @Override protected void onPause(){if(active)fail("App left foreground; tracking interrupted.");sm.unregisterListener(this);up=null;closeCamera();super.onPause();}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==10&&surfaceReady)openCamera();}
    @Override public void surfaceCreated(SurfaceHolder h){surfaceReady=true;openCamera();}
    @Override public void surfaceChanged(SurfaceHolder h,int format,int w,int hgt){}
    @Override public void surfaceDestroyed(SurfaceHolder h){surfaceReady=false;if(active)fail("Camera surface interrupted.");closeCamera();}
    private void openCamera(){
        if(cam!=null||!surfaceReady)return;
        if(!cv||gs==null){reason="OpenCV or gravity sensor unavailable.";refresh();return;}
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){reason="Camera permission required.";refresh();return;}
        try{
            int id=-1;Camera.CameraInfo ci=new Camera.CameraInfo();
            for(int i=0;i<Camera.getNumberOfCameras();i++){Camera.getCameraInfo(i,ci);if(ci.facing==Camera.CameraInfo.CAMERA_FACING_BACK){id=i;orientation=ci.orientation;break;}}
            if(id<0)throw new Exception("No rear camera");
            cam=Camera.open(id);Camera.Parameters p=cam.getParameters();Camera.Size best=null;double score=1e9;
            for(Camera.Size s:p.getSupportedPreviewSizes()){double k=Math.abs(s.width-640)+Math.abs(s.height-480);if(k<score){score=k;best=s;}}
            if(best==null)throw new Exception("No preview size");
            p.setPreviewSize(best.width,best.height);p.setPreviewFormat(android.graphics.ImageFormat.NV21);
            if(p.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO))p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO);
            cam.setParameters(p);p=cam.getParameters();width=p.getPreviewSize().width;height=p.getPreviewSize().height;
            double ha=p.getHorizontalViewAngle(),va=p.getVerticalViewAngle();
            if(!(ha>15&&ha<150&&va>15&&va<150))throw new Exception("Camera FOV unavailable");
            fx=width/(2*Math.tan(Math.toRadians(ha/2)));fy=height/(2*Math.tan(Math.toRadians(va/2)));
            cam.setDisplayOrientation(orientation);cam.setPreviewDisplay(surface.getHolder());cam.setPreviewCallback(this);cam.startPreview();reason="Set measured height; aim camera down.";refresh();
        }catch(Exception e){closeCamera();reason="Camera error: "+e.getMessage();refresh();}
    }
    private void closeCamera(){if(cam!=null){try{cam.setPreviewCallback(null);cam.stopPreview();cam.release();}catch(Exception ignored){}cam=null;}clearAnchor();}
    @Override public void onSensorChanged(SensorEvent e){
        double[] a={e.values[0],e.values[1],e.values[2]};double n=Math.sqrt(GroundMath.dot(a,a));if(n<6||n>14)return;
        a=GroundMath.unit(a);if(up==null)up=a;else up=GroundMath.unit(new double[]{.85*up[0]+.15*a[0],.85*up[1]+.15*a[1],.85*up[2]+.15*a[2]});
        gravityTime=SystemClock.elapsedRealtime();
    }
    @Override public void onAccuracyChanged(Sensor s,int a){}
    private void reset(){
        active=finished=lost=ready=false;ax=ay=x=y=yaw=liveYaw=0;anchorH=liveH=initialHeight;good=frames=misses=0;
        corners.clear();corners.add(new double[]{0,0});clearAnchor();reason="Set height and aim camera at level ground.";refresh();
    }
    private void begin(){
        if(lost||finished){toast("Reset to start a new survey.");return;}
        if(cam==null||up==null||up[2]<.94){toast("Camera must face level ground; hold screen upward.");return;}
        // Pausing ends a survey segment. Re-start requires returning to the same pose and height;
        // instead forbid resumption to avoid silently omitting motion during pause.
        if(frames>0){toast("Reset for a new continuous measurement.");return;}
        active=true;ready=false;misses=0;lastFrame=0;reason="Acquiring ground features…";refresh();
    }
    private void pause(){active=false;reason="Stopped. Reset for another measurement.";clearAnchor();refresh();}
    private void fail(String s){active=false;lost=true;ready=false;reason=s+" Reset required; no missing distance estimated.";clearAnchor();refresh();}
    private void clearAnchor(){if(anchor!=null){anchor.release();anchor=null;}anchorFeatures=null;}
    private boolean setAnchor(Mat m,double[] g){
        MatOfPoint pts=new MatOfPoint();Imgproc.goodFeaturesToTrack(m,pts,160,.015,9);Point[] a=pts.toArray();pts.release();
        if(a.length<24)return false;
        clearAnchor();anchor=m.clone();anchorFeatures=a;anchorUp=g.clone();ax=x;ay=y;yaw=liveYaw;anchorH=liveH;return true;
    }
    private double[] ray(Point p,double[] g){return GroundMath.ray((p.x-(width-1)*.5)/fx,(p.y-(height-1)*.5)/fy,orientation,g);}
    @Override public void onPreviewFrame(byte[] data,Camera camera){
        if(!active)return;long now=SystemClock.elapsedRealtime();if(now-lastFrame<85)return;lastFrame=now;
        if(up==null||now-gravityTime>400||up[2]<.94){fail("Tilt too large or gravity unavailable.");return;}
        double[] g=up.clone();Mat m=new Mat(height,width,CvType.CV_8UC1);
        try{
            if(data.length<width*height){fail("Invalid camera frame.");return;}m.put(0,0,data,0,width*height);
            if(anchor==null){
                if(!setAnchor(m,g)){reason="More textured ground needed. Hold still.";refresh();return;}
                ready=true;frames++;reason="Tracking ground. Move slowly.";refresh();return;
            }
            MatOfPoint2f p=new MatOfPoint2f(anchorFeatures),q=new MatOfPoint2f(),back=new MatOfPoint2f();
            MatOfByte st=new MatOfByte(),st2=new MatOfByte();MatOfFloat err=new MatOfFloat(),err2=new MatOfFloat();
            ArrayList<double[]> from=new ArrayList<>(),to=new ArrayList<>();
            try{
                Video.calcOpticalFlowPyrLK(anchor,m,p,q,st,err);
                Video.calcOpticalFlowPyrLK(m,anchor,q,back,st2,err2);
                Point[] a=q.toArray(),b=back.toArray();byte[] ok=st.toArray(),ok2=st2.toArray();float[] errors=err.toArray();
                int n=Math.min(anchorFeatures.length,Math.min(Math.min(a.length,b.length),Math.min(ok.length,Math.min(ok2.length,errors.length))));
                for(int i=0;i<n;i++){
                    if(ok[i]==0||ok2[i]==0||errors[i]>25||Math.hypot(b[i].x-anchorFeatures[i].x,b[i].y-anchorFeatures[i].y)>1.5||a[i].x<5||a[i].x>width-5||a[i].y<5||a[i].y>height-5)continue;
                    double[] u=ray(anchorFeatures[i],anchorUp),v=ray(a[i],g);if(u!=null&&v!=null){from.add(u);to.add(v);}
                }
            }finally{p.release();q.release();back.release();st.release();st2.release();err.release();err2.release();}
            GroundMath.Fit f=GroundMath.fit(from,to);
            if(f==null){ready=false;reason="Weak visual match; distance frozen.";if(++misses>=3)fail("Visual tracking lost.");else refresh();return;}
            double h=anchorH/f.scale();double[] d=f.displacement(anchorH);
            if(!Double.isFinite(h)||h<.12||h>3||Math.hypot(d[0],d[1])>anchorH*.48){fail("Height or motion outside tracking range.");return;}
            misses=0;ready=true;good=f.count;frames++;
            double[] world=GroundMath.rotate(d[0],d[1],yaw);x=ax+world[0];y=ay+world[1];liveH=h;liveYaw=yaw-f.angle();
            reason="Tracking: "+good+" ground features. Vertical scale excluded from distance.";
            // Keep a stable reference to avoid integrating frame-to-frame jitter.
            if(Math.hypot(d[0],d[1])>anchorH*.19||Math.abs(f.angle())>.24||Math.abs(Math.log(f.scale()))>.16){
                if(!setAnchor(m,g)){fail("Not enough features to extend tracking.");return;}
            }
            refresh();
        }catch(Throwable e){fail("Visual engine error: "+e.getClass().getSimpleName());}finally{m.release();}
    }
    private void mark(){double[] p=corners.get(corners.size()-1);if(Math.hypot(x-p[0],y-p[1])>.005)corners.add(new double[]{x,y});}
    private ArrayList<double[]> polygon(){ArrayList<double[]> p=new ArrayList<>(corners);double[] a=p.get(p.size()-1);if(Math.hypot(x-a[0],y-a[1])>.000001)p.add(new double[]{x,y});return p;}
    private double perimeter(){ArrayList<double[]> p=polygon();double s=0;for(int i=1;i<p.size();i++)s+=Math.hypot(p.get(i)[0]-p.get(i-1)[0],p.get(i)[1]-p.get(i-1)[1]);return s;}
    private String f(double n){return String.format(Locale.US,"%.3f",n);}
    private String report(){double d=Math.hypot(x,y),a=GroundMath.area(polygon());return (lost?"INCOMPLETE — tracking lost":finished?"Finished estimate":"Draft estimate")+"\nHorizontal displacement: "+f(d)+" m / "+f(d/.3048)+" ft\nX: "+f(x)+" m; forward Y: "+f(y)+" m"+(areaMode?"\nMarked boundary length: "+f(perimeter())+" m\nArea: "+f(a)+" m² / "+f(a/.09290304)+" ft² / "+f(a/4046.8564224)+" acres\nClosure gap: "+f(d)+" m":"")+"\nInitial lens height: "+f(initialHeight)+" m\nNo GPS. Approximate only; flat ground and known scale required.";}
    private void refresh(){if(result==null||sketch==null||start==null)return;
        double d=Math.hypot(x,y),a=GroundMath.area(polygon());
        result.setText(f(d)+" m  |  "+f(d/.3048)+" ft\n"+f(d*100)+" cm"+(areaMode?"\n"+f(a)+" m²  |  "+f(a/4046.8564224)+" acres\n"+f(a/.09290304)+" ft²":""));
        details.setText("Right X: "+f(x)+" m   Forward Y: "+f(y)+" m\nHeight estimate: "+f(liveH)+" m (not included)\nStarting height: "+f(initialHeight)+" m"+(areaMode?"\nMarked edges: "+f(perimeter())+" m | Closure: "+f(d)+" m":""));
        status.setText((lost?"INVALID / ":active?(ready?"LIVE / ":"HOLD / "):finished?"FINISHED / ":"STOPPED / ")+reason);
        start.setText(active?"Stop / pause":finished||lost||frames>0?"Reset required":"Start tracking");start.setEnabled(active||(!lost&&!finished&&frames==0));mode.setText(areaMode?"Mode: Land / room boundary":"Mode: Distance");sketch.invalidate();
    }
    private class Sketch extends View{
        android.graphics.Paint p=new android.graphics.Paint(3);Sketch(){super(VisualActivity.this);}
        @Override protected void onDraw(android.graphics.Canvas c){
            c.drawColor(Color.WHITE);ArrayList<double[]> a=polygon();double max=0.1;for(double[] v:a)max=Math.max(max,Math.max(Math.abs(v[0]),Math.abs(v[1])));
            float ox=getWidth()/2f,oy=getHeight()/2f;double s=Math.min(ox,oy)*.8/max;
            p.setColor(0xffd5dfeb);p.setStrokeWidth(1);c.drawLine(ox,0,ox,getHeight(),p);c.drawLine(0,oy,getWidth(),oy,p);
            p.setColor(BLUE);p.setStrokeWidth(dp(3));for(int i=1;i<a.size();i++){double[] u=a.get(i-1),v=a.get(i);c.drawLine((float)(ox+u[0]*s),(float)(oy-u[1]*s),(float)(ox+v[0]*s),(float)(oy-v[1]*s),p);}
            p.setColor(0xff159765);c.drawCircle(ox,oy,dp(5),p);p.setColor(BLUE);c.drawCircle((float)(ox+x*s),(float)(oy-y*s),dp(5),p);
        }
    }
}
