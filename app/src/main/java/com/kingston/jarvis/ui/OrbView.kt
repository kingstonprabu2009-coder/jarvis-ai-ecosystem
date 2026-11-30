package com.kingston.jarvis.ui

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Random
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.atan2
import kotlin.math.abs

class OrbView(context: Context) : GLSurfaceView(context), SensorEventListener {
    private val renderer = OrbRenderer()
    private val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val tiltSensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var lastX = 0f
    private var lastY = 0f
    private var lastSpan = 0f
    private var lastTouchAngle = 0f
    private var touchDownAt = 0L
    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        setZOrderOnTop(true)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
        preserveEGLContextOnPause = true
    }
    fun setMode(mode: Int) { renderer.mode = mode.coerceIn(0, 5) }
    fun setShapeIndex(index: Int) { renderer.shapeOverride = index.coerceIn(0, 4).toFloat() }
    fun setBatterySaver(enabled: Boolean) { renderer.batterySaver = enabled }
    fun setQualityLevel(level: Int) { renderer.qualityLevel = level.coerceIn(0, 2) }
    fun clearShapeOverride() { renderer.shapeOverride = -1f }
    fun setVoiceAmplitude(value: Float) { renderer.voiceAmplitude = value.coerceIn(0f, 1f) }
    fun setFrameListener(listener: (Float, Int) -> Unit) { renderer.frameListener = listener }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        tiltSensor?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }
    override fun onDetachedFromWindow() {
        sensors.unregisterListener(this)
        super.onDetachedFromWindow()
    }
    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) renderer.setTilt(event.values[0], event.values[1])
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX=e.x; lastY=e.y; touchDownAt=e.eventTime
                lastSpan=0f; renderer.gather=0f; renderer.pulse=1f
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if(e.pointerCount>=2){lastSpan=pointerSpan(e);lastTouchAngle=pointerAngle(e)}
                renderer.pulse=1f
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if(e.pointerCount>=2){
                    val span=pointerSpan(e).coerceAtLeast(1f)
                    val touchAngle=pointerAngle(e)
                    if(lastSpan>0f){
                        renderer.zoom=(renderer.zoom*(span/lastSpan)).coerceIn(0.62f,1.55f)
                        var angleDelta=touchAngle-lastTouchAngle
                        while(angleDelta>Math.PI.toFloat())angleDelta-=2f*Math.PI.toFloat()
                        while(angleDelta< -Math.PI.toFloat())angleDelta+=2f*Math.PI.toFloat()
                        renderer.dragX+=angleDelta*0.75f
                        // Relative pinch distance gives predictable 1→2→4→8 cluster steps
                        // across different screen densities and orb sizes.
                        val spreadDelta=(span/lastSpan-1f)*0.5f
                        renderer.spread=(renderer.spread+spreadDelta).coerceIn(0f,1f)
                        renderer.split=renderer.spread
                    }
                    lastSpan=span;lastTouchAngle=touchAngle
                }else{
                    val dx=e.x-lastX;val dy=e.y-lastY
                    renderer.dragX+=dx*0.006f
                    renderer.dragY+=dy*0.006f
                    val movement=sqrt(dx*dx+dy*dy)
                    renderer.spread=(renderer.spread+movement/width.toFloat().coerceAtLeast(1f)*0.32f).coerceIn(0f,1f)
                    renderer.split=renderer.spread
                    if(e.eventTime-touchDownAt>=480L)renderer.gather=1f
                    lastX=e.x;lastY=e.y
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                lastSpan=0f
                val remaining=(0 until e.pointerCount).firstOrNull{it!=e.actionIndex}
                if(remaining!=null){lastX=e.getX(remaining);lastY=e.getY(remaining)}
                return true
            }
            MotionEvent.ACTION_UP -> {
                renderer.gather=if(e.eventTime-touchDownAt>=480L)1f else 0f
                renderer.pulse=1f
                renderer.burst=1f
                lastSpan=0f
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                renderer.gather=0f;renderer.burst=0f;lastSpan=0f
                return true
            }
        }
        return true
    }

    private fun pointerSpan(event:MotionEvent):Float{
        if(event.pointerCount<2)return 0f
        val dx=event.getX(0)-event.getX(1);val dy=event.getY(0)-event.getY(1)
        return sqrt(dx*dx+dy*dy)
    }
    private fun pointerAngle(event:MotionEvent):Float{
        if(event.pointerCount<2)return 0f
        return atan2(event.getY(1)-event.getY(0),event.getX(1)-event.getX(0))
    }
    fun debugGestureState():FloatArray=renderer.gestureState()
    fun debugClusterCount():Int=renderer.clusterCount()
    fun debugFrameSamples():FloatArray=renderer.frameSamplesSnapshot()
    fun resetFrameSamples(){renderer.resetFrameSamples();requestRender()}
    fun debugRenderState():String="attached=$isAttachedToWindow shown=$isShown size=${width}x$height ${renderer.debugRenderState()}"
    fun resetGestures(){renderer.zoom=1f;renderer.split=0f;renderer.spread=0f;renderer.gather=0f;renderer.burst=0f;renderer.dragX=0f;renderer.dragY=0f}
}

private class OrbRenderer : GLSurfaceView.Renderer {
    @Volatile var mode=0
    @Volatile var pulse=0f
    @Volatile var dragX=0f
    @Volatile var dragY=0f
    @Volatile var zoom=1f
    @Volatile var split=0f
    @Volatile var spread=0f
    @Volatile var gather=0f
    @Volatile var burst=0f
    @Volatile var voiceAmplitude=0f
    @Volatile var shapeOverride=-1f
    @Volatile var batterySaver=false
    @Volatile var qualityLevel=2
    @Volatile var frameListener: ((Float,Int)->Unit)?=null
    private var tiltX=0f
    private var tiltY=0f
    private var targetTiltX=0f
    private var targetTiltY=0f
    private var width=1
    private var height=1
    private var aspectScaleX=1f
    private var aspectScaleY=1f
    private var particleProgram=0
    private var ringProgram=0
    private var sphereProgram=0
    private var lineProgram=0
    private var fallbackProgram=0
    private var fallbackOrb=buf(floatArrayOf(0f, 0f))
    private var useFallbackOrb=false
    private lateinit var particles: FloatBuffer
    private lateinit var rings: List<FloatBuffer>
    private lateinit var sphere: FloatBuffer
    private lateinit var filaments: FloatBuffer
    private lateinit var wireframe: FloatBuffer
    private var wireVertices=0
    private var sphereVertices=0
    private val uniformLocations=HashMap<Int,Map<String,Int>>()
    private val attributeLocations=HashMap<Int,Map<String,Int>>()
    private val frameSampleLock=Any()
    private val frameIntervalSamples=FloatArray(512)
    private var frameSampleCount=0
    private var frameSampleIndex=0
    private val ringRadii=floatArrayOf(1.05f,1.2f,1.35f,1.5f,1.65f)
    private val ringTilts=floatArrayOf(.18f,.66f,1.14f,1.72f,2.2f)
    private val ringSpeeds=floatArrayOf(.5f,-.38f,.28f,-.22f,.16f)
    private val maxParticles=5600
    // Start at balanced quality; sustained fast devices ramp toward the full 5,600 particles.
    private var activeParticles=3200
    private var adaptiveParticleCap=3200
    private var lowFpsWindows=0
    private var highFpsWindows=0
    private var angle=0f
    @Volatile private var lastFrameNs=0L
    @Volatile private var surfaceReady=false
    @Volatile private var drawCount=0L
    private var fpsFrames=0
    private var fpsStartNs=0L
    private val vertexParticles = """
        attribute vec3 aPos;
        attribute float aPhase;
        uniform float uTime;
        uniform float uShape;
        uniform float uSize;
        uniform float uDragX;
        uniform float uDragY;
        uniform float uTiltX;
        uniform float uTiltY;
        uniform float uAmp;
        uniform float uPulse;
        uniform float uZoom;
        uniform float uSplit;
        uniform float uSpread;
        uniform float uGather;
        uniform float uBurst;
        uniform float uScaleX; uniform float uScaleY;
        varying float vGlow;
        vec3 morphPoint(vec3 p,float phase,float strand){
          vec3 d=normalize(p);
          vec3 cube=d*(1.10/max(max(abs(d.x),abs(d.y)),abs(d.z)));
          vec3 wave=vec3(p.x,p.y+sin(p.x*5.5+uTime*1.1)*0.20,p.z);
          float h=p.y*7.2+uTime*0.75+strand*3.14159;
          vec3 helix=vec3(cos(h)*0.88,p.y*1.10,sin(h)*0.88);
          float theta=atan(d.z,d.x);float phi=asin(clamp(d.y,-1.0,1.0));
          float r=0.78+0.18*cos(phi*3.0);
          vec3 torus=vec3(r*cos(theta),0.18*sin(phi*3.0),r*sin(theta));
          float s=mod(phase,5.0);float t=fract(s);t=t*t*(3.0-2.0*t);
          if(s<1.0)return mix(p,cube,t);
          if(s<2.0)return mix(cube,wave,t);
          if(s<3.0)return mix(wave,helix,t);
          if(s<4.0)return mix(helix,torus,t);
          return mix(torus,p,t);
        }
        void main(){
          float t=uTime*(0.25+0.18*sin(aPhase));
          float radial=length(aPos.xz);
          float burst=pow(max(0.0,sin(uTime*0.62)),10.0);
          float flow=sin(t+aPhase)*0.035+uAmp*0.08;
          float strand=mod(floor(aPhase*2.0),2.0);
          vec3 shaped=morphPoint(aPos,uShape,strand);
          float clusterCount=uSplit<0.22?1.0:(uSplit<0.48?2.0:(uSplit<0.76?4.0:8.0));
          float clusterId=mod(floor(aPhase*1.2732395),clusterCount);
          float clusterAngle=6.2831853*clusterId/clusterCount+uTime*0.28+sin(uTime*0.7+clusterId)*0.16;
          float clusterRadius=0.52+uSpread*1.18+sin(uTime*1.15+clusterId*1.7)*0.12;
          vec3 clusterCenter=vec3(cos(clusterAngle)*clusterRadius,sin(clusterId*2.399)*0.52,sin(clusterAngle)*clusterRadius);
          vec3 separated=clusterCenter+normalize(aPos)*0.23;
          shaped=mix(shaped,separated,clamp(uSplit,0.0,1.0));
          shaped=mix(shaped,vec3(0.0),clamp(uGather,0.0,1.0)*0.88);
          burst=max(burst,uBurst);
          float rr=1.0+flow+burst*0.62+uAmp*0.08+uPulse*0.18;
          float x=shaped.x*cos(t)-shaped.z*sin(t);
          float z=shaped.x*sin(t)+shaped.z*cos(t);
          float y=shaped.y+sin(t*1.7+aPhase)*0.025;
          x*=rr;z*=rr;
          float yy=y*cos(uTiltX+uDragY)-z*sin(uTiltX+uDragY);
          float zz=y*sin(uTiltX+uDragY)+z*cos(uTiltX+uDragY);
          float xx=x*cos(uTiltY+uDragX)-zz*sin(uTiltY+uDragX);
          float z2=x*sin(uTiltY+uDragX)+zz*cos(uTiltY+uDragX);
          float persp=1.0/(1.8+z2*0.18);
          float scaleX=uScaleX*0.78;
          float scaleY=uScaleY*0.78;
          gl_Position=vec4(xx*persp*1.9*uZoom*scaleX,yy*persp*1.9*uZoom*scaleY,z2*0.05,1.0);
          gl_PointSize=uSize*(0.85+0.3*(1.0-radial))*(1.0+burst*1.5+uAmp*0.4+uPulse*0.7)*persp;
          vGlow=0.55+0.45*sin(t*2.0+aPhase)+burst*0.3;
        }
    """.trimIndent()
    private val fragmentParticles = """
        precision mediump float;
        uniform vec4 uColor;
        varying float vGlow;
        void main(){
          vec2 p=gl_PointCoord-0.5;
          float d=length(p);
          float core=smoothstep(0.18,0.0,d);
          float halo=smoothstep(0.5,0.08,d);
          float a=max(core,halo*0.88)*vGlow;
          gl_FragColor=vec4(uColor.rgb,a*uColor.a);
        }
    """.trimIndent()
    private val vertexRing = """
        attribute vec3 aPos;
        uniform float uTime; uniform float uTiltX; uniform float uTiltY;
        uniform float uDragX; uniform float uDragY; uniform float uRadius;
        uniform float uSpeed; uniform float uPerspective; uniform float uZoom; uniform float uScaleX; uniform float uScaleY;
        void main(){
          float a=uTime*uSpeed;
          float x=aPos.x*cos(a)-aPos.z*sin(a);
          float z=aPos.x*sin(a)+aPos.z*cos(a);
          float y=aPos.y*cos(uTiltX+uDragY)-z*sin(uTiltX+uDragY);
          float zz=aPos.y*sin(uTiltX+uDragY)+z*cos(uTiltX+uDragY);
          float xx=x*cos(uTiltY+uDragX)-zz*sin(uTiltY+uDragX);
          float z2=x*sin(uTiltY+uDragX)+zz*cos(uTiltY+uDragX);
          float k=1.0/(1.75+z2*uPerspective);
          float scaleX=uScaleX*0.78;
          float scaleY=uScaleY*0.78;
          gl_Position=vec4(xx*uRadius*k*uZoom*scaleX, y*uRadius*k*uZoom*scaleY, z2*0.08,1.0);
        }
    """.trimIndent()
    private val fragmentRing = """
        precision mediump float; uniform vec4 uColor; uniform float uAlpha; uniform float uSplit;
        void main(){gl_FragColor=vec4(uColor.rgb,uColor.a*uAlpha*(1.0-uSplit*0.52));}
    """.trimIndent()
    private val vertexSphere = """
        precision mediump float;
        attribute vec3 aPos; uniform float uTime; uniform float uPulse; uniform float uShape;
        uniform float uDragX; uniform float uDragY; uniform float uTiltX; uniform float uTiltY;
        uniform float uZoom; uniform float uScaleX; uniform float uScaleY;
        varying vec3 vN; varying vec3 vP;
        vec3 morphPoint(vec3 p,float phase){
          vec3 d=normalize(p);
          vec3 cube=d*(0.90/max(max(abs(d.x),abs(d.y)),abs(d.z)));
          vec3 wave=vec3(p.x,p.y+sin(p.x*5.5+uTime*1.1)*0.14,p.z);
          float h=p.y*7.2+uTime*0.65;
          vec3 helix=vec3(cos(h)*0.70,p.y*0.86,sin(h)*0.70);
          float theta=atan(d.z,d.x);float phi=asin(clamp(d.y,-1.0,1.0));
          float r=0.68+0.16*cos(phi*3.0);
          vec3 torus=vec3(r*cos(theta),0.16*sin(phi*3.0),r*sin(theta));
          float s=mod(phase,5.0);float t=fract(s);t=t*t*(3.0-2.0*t);
          if(s<1.0)return mix(p,cube,t);
          if(s<2.0)return mix(cube,wave,t);
          if(s<3.0)return mix(wave,helix,t);
          if(s<4.0)return mix(helix,torus,t);
          return mix(torus,p,t);
        }
        void main(){
          vec3 shaped=morphPoint(aPos,uShape);
          float burst=pow(max(0.0,sin(uTime*0.62)),8.0);
          float s=1.0+uPulse*0.035+burst*0.06+sin(uTime*1.5)*0.008;
          float x=shaped.x*s*cos(uTime*0.09)-shaped.z*s*sin(uTime*0.09);
          float z=shaped.x*s*sin(uTime*0.09)+shaped.z*s*cos(uTime*0.09);
          float y=shaped.y*s;
          float yy=y*cos(uTiltX+uDragY)-z*sin(uTiltX+uDragY);
          float zz=y*sin(uTiltX+uDragY)+z*cos(uTiltX+uDragY);
          float xx=x*cos(uTiltY+uDragX)-zz*sin(uTiltY+uDragX);
          float z2=x*sin(uTiltY+uDragX)+zz*cos(uTiltY+uDragX);
          vN=normalize(vec3(xx,yy,z2));vP=vec3(xx,yy,z2);
          float scaleX=uScaleX*0.78;
          float scaleY=uScaleY*0.78;
          gl_Position=vec4(xx*0.92*uZoom*scaleX,yy*0.92*uZoom*scaleY,z2*0.08,1.0);
        }
    """.trimIndent()
    private val fragmentSphere = """
        precision mediump float; varying vec3 vN; varying vec3 vP;
        uniform vec4 uColor; uniform float uTime; uniform float uPulse; uniform float uAmp; uniform float uSplit;
        void main(){
          vec3 n=normalize(vN);
          float fres=pow(1.0-max(dot(n,vec3(0.0,0.0,1.0)),0.0),3.2);
          float core=exp(-dot(vP.xy,vP.xy)*19.0);
          float energy=0.5+0.5*sin(atan(vP.y,vP.x)*18.0+uTime*2.0);
          float alpha=(0.035+fres*0.42+core*0.25+uPulse*0.05+uAmp*0.12)*(1.0-uSplit*0.68);
          vec3 c=mix(uColor.rgb,vec3(0.35,0.98,1.0),clamp(fres+core*energy,0.0,1.0));
          gl_FragColor=vec4(c,alpha);
        }
    """.trimIndent()
    private val vertexLine = """
        attribute vec3 aPos; uniform float uTime; uniform float uShape; uniform float uDragX; uniform float uDragY; uniform float uZoom; uniform float uScaleX; uniform float uScaleY;
        vec3 morphPoint(vec3 p,float phase){
          vec3 d=normalize(p);vec3 cube=d*(0.88/max(max(abs(d.x),abs(d.y)),abs(d.z)));
          vec3 wave=vec3(p.x,p.y+sin(p.x*5.5+uTime)*0.14,p.z);
          float h=p.y*7.2+uTime*0.55;vec3 helix=vec3(cos(h)*0.68,p.y*0.84,sin(h)*0.68);
          float theta=atan(d.z,d.x);float phi=asin(clamp(d.y,-1.0,1.0));float r=0.66+0.15*cos(phi*3.0);
          vec3 torus=vec3(r*cos(theta),0.15*sin(phi*3.0),r*sin(theta));
          float s=mod(phase,5.0);float t=fract(s);t=t*t*(3.0-2.0*t);
          if(s<1.0)return mix(p,cube,t);if(s<2.0)return mix(cube,wave,t);if(s<3.0)return mix(wave,helix,t);if(s<4.0)return mix(helix,torus,t);return mix(torus,p,t);
        }
        void main(){vec3 p=morphPoint(aPos,uShape);float a=uTime*0.18;float x=p.x*cos(a)-p.z*sin(a);float z=p.x*sin(a)+p.z*cos(a);float y=p.y*cos(uDragY)-z*sin(uDragY);float zz=p.y*sin(uDragY)+z*cos(uDragY);float xx=x*cos(uDragX)-zz*sin(uDragX);float sx=uScaleX*0.78;float sy=uScaleY*0.78;gl_Position=vec4(xx*uZoom*sx,y*uZoom*sy,z*0.05,1.0);}
    """.trimIndent()
    private val fragmentLine = """precision mediump float;uniform vec4 uColor;void main(){gl_FragColor=vec4(uColor.rgb,0.42);}"""

    fun gestureState()=floatArrayOf(zoom,split,spread,gather,burst,dragX,dragY)
    fun clusterCount()=when{split<0.22f->1;split<0.48f->2;split<0.76f->4;else->8}
    fun resetFrameSamples(){synchronized(frameSampleLock){frameSampleCount=0;frameSampleIndex=0};lastFrameNs=System.nanoTime()}
    fun debugRenderState():String="surfaceReady=$surfaceReady draws=$drawCount samples=${frameSamplesSnapshot().size}"
    fun frameSamplesSnapshot():FloatArray=synchronized(frameSampleLock){
        val size=frameSampleCount.coerceAtMost(frameIntervalSamples.size)
        val start=if(frameSampleCount<frameIntervalSamples.size)0 else frameSampleIndex
        FloatArray(size){index->frameIntervalSamples[(start+index)%frameIntervalSamples.size]}
    }
    private fun cacheLocations(program:Int,uniforms:List<String>,attributes:List<String>){
        if(program==0)return
        uniformLocations[program]=uniforms.associateWith{name->GLES20.glGetUniformLocation(program,name)}
        attributeLocations[program]=attributes.associateWith{name->GLES20.glGetAttribLocation(program,name)}
    }
    private fun uniform(program:Int,name:String)=uniformLocations[program]?.get(name)?:-1
    private fun attribute(program:Int,name:String)=attributeLocations[program]?.get(name)?:-1
    fun setTilt(x:Float,y:Float){targetTiltX=(y/9.8f).coerceIn(-0.18f,0.18f);targetTiltY=(x/9.8f).coerceIn(-0.18f,0.18f)}
    override fun onSurfaceCreated(gl:GL10?,config:EGLConfig?){
        GLES20.glClearColor(0f,0f,0f,0f)
        surfaceReady=true;drawCount=0L
        // Never draw with an unlinked program or an inactive/invalid attribute.
        particleProgram=make("particles",vertexParticles,fragmentParticles,"aPos","aPhase")
        ringProgram=make("rings",vertexRing,fragmentRing,"aPos")
        sphereProgram=make("sphere",vertexSphere,fragmentSphere,"aPos")
        lineProgram=make("lines",vertexLine,fragmentLine,"aPos")
        uniformLocations.clear();attributeLocations.clear()
        cacheLocations(particleProgram,listOf("uTime","uShape","uPulse","uZoom","uSplit","uSpread","uGather","uBurst","uSize","uDragX","uDragY","uTiltX","uTiltY","uAmp","uColor","uScaleX","uScaleY"),listOf("aPos","aPhase"))
        cacheLocations(ringProgram,listOf("uColor","uSplit","uZoom","uTime","uDragX","uDragY","uTiltX","uTiltY","uRadius","uSpeed","uPerspective","uAlpha","uScaleX","uScaleY"),listOf("aPos"))
        cacheLocations(sphereProgram,listOf("uTime","uShape","uPulse","uAmp","uDragX","uDragY","uTiltX","uTiltY","uZoom","uSplit","uColor","uScaleX","uScaleY"),listOf("aPos"))
        cacheLocations(lineProgram,listOf("uTime","uShape","uDragX","uDragY","uZoom","uColor","uScaleX","uScaleY"),listOf("aPos"))
        useFallbackOrb = listOf(particleProgram,ringProgram,sphereProgram,lineProgram).any { it == 0 }
        if (useFallbackOrb) {
            android.util.Log.e("JarvisOrb", "Orb shader pipeline failed validation; switching to safe fallback orb")
            fallbackProgram=makeFallbackProgram()
            cacheLocations(fallbackProgram,listOf("uScaleX","uScaleY"),listOf("aPosition"))
        }
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE)
        val rand=Random(412)
        val data=FloatArray(maxParticles*4)
        for(i in 0 until maxParticles){
            val theta=rand.nextFloat()*6.283185f
            val z=rand.nextFloat()*2f-1f
            val rr=sqrt(1f-z*z)
            val shell=1.04f+rand.nextFloat()*0.42f
            data[i*4]=cos(theta)*rr*shell
            data[i*4+1]=z*shell
            data[i*4+2]=sin(theta)*rr*shell
            data[i*4+3]=rand.nextFloat()*6.283185f
        }
        particles=buf(data)
        rings=(0 until 5).map{idx->
            val q=FloatArray(3*241)
            for(i in 0..240){val t=i/240f*6.283185f;q[i*3]=cos(t);q[i*3+1]=0f;q[i*3+2]=sin(t)}
            buf(q)
        }
        val mesh=ArrayList<Float>()
        val lat=22;val lon=44
        for(y in 0 until lat){
            val p0=Math.PI*y/lat;val p1=Math.PI*(y+1)/lat
            for(x in 0 until lon){
                val t0=2*Math.PI*x/lon;val t1=2*Math.PI*(x+1)/lon
                val a=point(p0,t0);val b=point(p1,t0);val c=point(p1,t1);val d=point(p0,t1)
                mesh.addAll(a);mesh.addAll(b);mesh.addAll(c);mesh.addAll(a);mesh.addAll(c);mesh.addAll(d)
            }
        }
        sphereVertices=mesh.size/3;sphere=buf(mesh.toFloatArray())
        val lines=FloatArray(120*2*3)
        for(i in 0 until 120){
            val t=i/120f*6.283185f
            val r=0.36f
            lines[i*6]=cos(t)*r*1.75f;lines[i*6+1]=sin(t)*r*1.75f;lines[i*6+2]=0f
            lines[i*6+3]=cos(t)*(.56f)*1.75f;lines[i*6+4]=sin(t)*(.56f)*1.75f;lines[i*6+5]=0f
        }
        filaments=buf(lines)
        val wire=ArrayList<Float>()
        for(latIndex in 1..14){
            val p=Math.PI*latIndex/15.0
            for(i in 0 until 64){
                val t0=2*Math.PI*i/64.0;val t1=2*Math.PI*(i+1)/64.0
                wire.addAll(point(p,t0).map{it*.88f});wire.addAll(point(p,t1).map{it*.88f})
            }
        }
        for(lonIndex in 0 until 24){
            val t=2*Math.PI*lonIndex/24.0
            for(i in 0 until 32){
                val p0=Math.PI*i/32.0;val p1=Math.PI*(i+1)/32.0
                wire.addAll(point(p0,t).map{it*.88f});wire.addAll(point(p1,t).map{it*.88f})
            }
        }
        wireVertices=wire.size/3
        wireframe=buf(wire.toFloatArray())
    }
    override fun onSurfaceChanged(gl:GL10?,w:Int,h:Int){width=w;height=h;surfaceReady=true;val scale=orbViewportScale(w,h);aspectScaleX=scale.x;aspectScaleY=scale.y;GLES20.glViewport(0,0,w,h)}
    override fun onDrawFrame(gl:GL10?){
        drawCount++
        val now=System.nanoTime()
        if(lastFrameNs!=0L){
            val ms=(now-lastFrameNs)/1_000_000f
            synchronized(frameSampleLock){
                frameIntervalSamples[frameSampleIndex]=ms
                frameSampleIndex=(frameSampleIndex+1)%frameIntervalSamples.size
                frameSampleCount++
            }
            fpsFrames++
            if(now-fpsStartNs>1_000_000_000L){
                val fps=fpsFrames*1_000_000_000f/(now-fpsStartNs).coerceAtLeast(1L)
                frameListener?.let{listener->postFrame(listener,ms,fps.toInt())}
                // Only adapt the full-quality orb after sustained, measured frame-rate pressure.
                // Keep the complete mesh, five rings, filaments and other effects intact.
                if(batterySaver || qualityLevel<2) {
                    lowFpsWindows=0;highFpsWindows=0;adaptiveParticleCap=maxParticles
                } else if(fps<42f) {
                    lowFpsWindows++;highFpsWindows=0
                    if(lowFpsWindows>=2) {
                        adaptiveParticleCap=(adaptiveParticleCap-1400).coerceAtLeast(1800)
                        lowFpsWindows=0
                    }
                } else if(fps>56f) {
                    highFpsWindows++;lowFpsWindows=0
                    if(highFpsWindows>=3) {
                        adaptiveParticleCap=(adaptiveParticleCap+1400).coerceAtMost(maxParticles)
                        highFpsWindows=0
                    }
                } else { lowFpsWindows=0;highFpsWindows=0 }
                val qualityCap=if(batterySaver)1200 else when(qualityLevel){0->1800;1->3200;else->adaptiveParticleCap}
                activeParticles=minOf(maxParticles,qualityCap)
                fpsFrames=0;fpsStartNs=now
            }
        }else fpsStartNs=now
        lastFrameNs=now
        angle+=0.014f
        pulse=(pulse*0.94f).coerceAtLeast(0f)
        burst=(burst*0.93f).coerceAtLeast(0f)
        spread=(spread*0.9975f).coerceAtLeast(0f)
        split=(split*0.9975f).coerceAtLeast(0f)
        gather=(gather*0.94f).coerceAtLeast(0f)
        tiltX+=(targetTiltX-tiltX)*0.035f;tiltY+=(targetTiltY-tiltY)*0.035f
        val amp=voiceAmplitude
        val shape=if(shapeOverride>=0f)shapeOverride else angle*0.38f
        val color=when(mode){
            1->floatArrayOf(0.02f,0.82f,1f,0.94f)
            2->floatArrayOf(0.68f,0.24f,1f,0.95f)
            3->floatArrayOf(1f,0.68f,0.18f,0.95f)
            4->floatArrayOf(0.12f,0.92f,0.64f,0.92f)
            5->floatArrayOf(1f,0.12f,0.2f,0.96f)
            else->floatArrayOf(0.05f,0.62f,1f,0.88f)
        }
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        if (useFallbackOrb) {
            drawFallbackOrb(color)
            return
        }
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE)
        GLES20.glUseProgram(sphereProgram)
        val sa=attribute(sphereProgram,"aPos")
        GLES20.glEnableVertexAttribArray(sa);GLES20.glVertexAttribPointer(sa,3,GLES20.GL_FLOAT,false,0,sphere)
        GLES20.glUniform1f(uniform(sphereProgram,"uTime"),angle)
        GLES20.glUniform1f(uniform(sphereProgram,"uShape"),shape)
        GLES20.glUniform1f(uniform(sphereProgram,"uPulse"),pulse)
        GLES20.glUniform1f(uniform(sphereProgram,"uAmp"),amp)
        GLES20.glUniform1f(uniform(sphereProgram,"uDragX"),dragX)
        GLES20.glUniform1f(uniform(sphereProgram,"uDragY"),dragY)
        GLES20.glUniform1f(uniform(sphereProgram,"uTiltX"),tiltX)
        GLES20.glUniform1f(uniform(sphereProgram,"uTiltY"),tiltY)
        GLES20.glUniform1f(uniform(sphereProgram,"uZoom"),zoom)
        GLES20.glUniform1f(uniform(sphereProgram,"uScaleX"),aspectScaleX);GLES20.glUniform1f(uniform(sphereProgram,"uScaleY"),aspectScaleY)
        GLES20.glUniform1f(uniform(sphereProgram,"uSplit"),split)
        GLES20.glUniform4fv(uniform(sphereProgram,"uColor"),1,color,0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,sphereVertices);GLES20.glDisableVertexAttribArray(sa)
        GLES20.glUseProgram(lineProgram)
        val la=attribute(lineProgram,"aPos")
        GLES20.glEnableVertexAttribArray(la)
        GLES20.glVertexAttribPointer(la,3,GLES20.GL_FLOAT,false,0,wireframe)
        GLES20.glUniform1f(uniform(lineProgram,"uTime"),angle)
        GLES20.glUniform1f(uniform(lineProgram,"uShape"),shape)
        GLES20.glUniform1f(uniform(lineProgram,"uDragX"),dragX+tiltY)
        GLES20.glUniform1f(uniform(lineProgram,"uDragY"),dragY+tiltX)
        GLES20.glUniform1f(uniform(lineProgram,"uZoom"),zoom)
        GLES20.glUniform1f(uniform(lineProgram,"uScaleX"),aspectScaleX);GLES20.glUniform1f(uniform(lineProgram,"uScaleY"),aspectScaleY)
        GLES20.glUniform4fv(uniform(lineProgram,"uColor"),1,color,0)
        GLES20.glLineWidth(1f)
        GLES20.glDrawArrays(GLES20.GL_LINES,0,wireVertices)
        GLES20.glVertexAttribPointer(la,3,GLES20.GL_FLOAT,false,0,filaments)
        GLES20.glDrawArrays(GLES20.GL_LINES,0,240)
        GLES20.glDisableVertexAttribArray(la)
        GLES20.glUseProgram(ringProgram)
        val ra=attribute(ringProgram,"aPos");GLES20.glEnableVertexAttribArray(ra)
        GLES20.glUniform4fv(uniform(ringProgram,"uColor"),1,color,0)
        GLES20.glUniform1f(uniform(ringProgram,"uSplit"),split)
        GLES20.glUniform1f(uniform(ringProgram,"uZoom"),zoom)
        GLES20.glUniform1f(uniform(ringProgram,"uTime"),angle)
        GLES20.glUniform1f(uniform(ringProgram,"uDragX"),dragX)
        GLES20.glUniform1f(uniform(ringProgram,"uDragY"),dragY)
        GLES20.glUniform1f(uniform(ringProgram,"uTiltX"),tiltX)
        GLES20.glUniform1f(uniform(ringProgram,"uTiltY"),tiltY)
        GLES20.glUniform1f(uniform(ringProgram,"uScaleX"),aspectScaleX);GLES20.glUniform1f(uniform(ringProgram,"uScaleY"),aspectScaleY)
        GLES20.glLineWidth(1.5f)
        for(i in rings.indices){
            GLES20.glVertexAttribPointer(ra,3,GLES20.GL_FLOAT,false,0,rings[i])
            GLES20.glUniform1f(uniform(ringProgram,"uRadius"),ringRadii[i])
            GLES20.glUniform1f(uniform(ringProgram,"uTiltX"),ringTilts[i])
            GLES20.glUniform1f(uniform(ringProgram,"uTiltY"),ringTilts[(i+2)%5]*.65f)
            GLES20.glUniform1f(uniform(ringProgram,"uSpeed"),ringSpeeds[i])
            GLES20.glUniform1f(uniform(ringProgram,"uPerspective"),.16f)
            GLES20.glUniform1f(uniform(ringProgram,"uAlpha"),.55f+(i%2)*.18f)
            GLES20.glDrawArrays(GLES20.GL_LINE_LOOP,0,241)
        }
        GLES20.glDisableVertexAttribArray(ra)
        GLES20.glUseProgram(particleProgram)
        val pa=attribute(particleProgram,"aPos")
        val phase=attribute(particleProgram,"aPhase")
        GLES20.glEnableVertexAttribArray(pa);GLES20.glVertexAttribPointer(pa,3,GLES20.GL_FLOAT,false,16,particles)
        GLES20.glEnableVertexAttribArray(phase);GLES20.glVertexAttribPointer(phase,1,GLES20.GL_FLOAT,false,16,particles.position(3));particles.position(0)
        GLES20.glUniform1f(uniform(particleProgram,"uTime"),angle*(if(mode==2)2.8f else 1f))
        GLES20.glUniform1f(uniform(particleProgram,"uShape"),shape)
        GLES20.glUniform1f(uniform(particleProgram,"uPulse"),pulse)
        GLES20.glUniform1f(uniform(particleProgram,"uZoom"),zoom)
        GLES20.glUniform1f(uniform(particleProgram,"uSplit"),split)
        GLES20.glUniform1f(uniform(particleProgram,"uSpread"),spread)
        GLES20.glUniform1f(uniform(particleProgram,"uGather"),gather)
        GLES20.glUniform1f(uniform(particleProgram,"uBurst"),burst)
        GLES20.glUniform1f(uniform(particleProgram,"uSize"),if(mode==1)7.0f else 6.0f)
        GLES20.glUniform1f(uniform(particleProgram,"uDragX"),dragX)
        GLES20.glUniform1f(uniform(particleProgram,"uDragY"),dragY)
        GLES20.glUniform1f(uniform(particleProgram,"uTiltX"),tiltX)
        GLES20.glUniform1f(uniform(particleProgram,"uTiltY"),tiltY)
        GLES20.glUniform1f(uniform(particleProgram,"uAmp"),amp)
        GLES20.glUniform1f(uniform(particleProgram,"uScaleX"),aspectScaleX);GLES20.glUniform1f(uniform(particleProgram,"uScaleY"),aspectScaleY)
        GLES20.glUniform4fv(uniform(particleProgram,"uColor"),1,color,0)
        GLES20.glDrawArrays(GLES20.GL_POINTS,0,activeParticles)
        GLES20.glDisableVertexAttribArray(pa);GLES20.glDisableVertexAttribArray(phase)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }
    private fun postFrame(listener:(Float,Int)->Unit,ms:Float,fps:Int){android.os.Handler(android.os.Looper.getMainLooper()).post{listener(ms,fps)}}
    private fun point(p:Double,t:Double)=listOf((sin(p)*cos(t)).toFloat(),cos(p).toFloat(),(sin(p)*sin(t)).toFloat())
    private fun buf(a:FloatArray)=ByteBuffer.allocateDirect(a.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply{put(a);position(0)}
    private fun compileShader(label:String,type:Int,src:String):Int {
        val shader=GLES20.glCreateShader(type)
        if (shader == 0) { android.util.Log.e("JarvisOrb", "$label: glCreateShader returned 0"); return 0 }
        GLES20.glShaderSource(shader,src)
        GLES20.glCompileShader(shader)
        val status=IntArray(1)
        GLES20.glGetShaderiv(shader,GLES20.GL_COMPILE_STATUS,status,0)
        val info=GLES20.glGetShaderInfoLog(shader).orEmpty()
        if (status[0] == 0) {
            android.util.Log.e("JarvisOrb", "$label shader compile failed: $info")
            GLES20.glDeleteShader(shader)
            return 0
        }
        if (info.isNotBlank()) android.util.Log.i("JarvisOrb", "$label shader info: $info")
        return shader
    }

    private fun make(label:String,v:String,f:String,vararg requiredAttributes:String):Int {
        val vertex=compileShader("$label vertex",GLES20.GL_VERTEX_SHADER,v)
        if (vertex == 0) return 0
        val fragment=compileShader("$label fragment",GLES20.GL_FRAGMENT_SHADER,f)
        if (fragment == 0) { GLES20.glDeleteShader(vertex); return 0 }
        val program=GLES20.glCreateProgram()
        if (program == 0) { GLES20.glDeleteShader(vertex); GLES20.glDeleteShader(fragment); return 0 }
        GLES20.glAttachShader(program,vertex)
        GLES20.glAttachShader(program,fragment)
        GLES20.glLinkProgram(program)
        val status=IntArray(1)
        GLES20.glGetProgramiv(program,GLES20.GL_LINK_STATUS,status,0)
        val info=GLES20.glGetProgramInfoLog(program).orEmpty()
        GLES20.glDeleteShader(vertex)
        GLES20.glDeleteShader(fragment)
        if (status[0] == 0) {
            android.util.Log.e("JarvisOrb", "$label program link failed: $info")
            GLES20.glDeleteProgram(program)
            return 0
        }
        val maxAttribs=IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_MAX_VERTEX_ATTRIBS,maxAttribs,0)
        for (name in requiredAttributes) {
            val location=GLES20.glGetAttribLocation(program,name)
            android.util.Log.i("JarvisOrb", "$label attribute $name=$location (max=${maxAttribs[0]})")
            if (location < 0 || location >= maxAttribs[0]) {
                android.util.Log.e("JarvisOrb", "$label invalid required attribute $name=$location")
                GLES20.glDeleteProgram(program)
                return 0
            }
        }
        if (info.isNotBlank()) android.util.Log.i("JarvisOrb", "$label program info: $info")
        return program
    }

    private fun makeFallbackProgram():Int {
        val vertex="""attribute vec2 aPosition; uniform float uScaleX; uniform float uScaleY; void main(){ float sx=uScaleX*0.78; float sy=uScaleY*0.78; gl_Position=vec4(aPosition.x*sx,aPosition.y*sy,0.0,1.0); gl_PointSize=180.0; }"""
        val fragment="""precision mediump float; void main(){ vec2 p=gl_PointCoord-vec2(0.5); float d=length(p); float core=1.0-smoothstep(0.08,0.5,d); float halo=1.0-smoothstep(0.22,0.5,d); gl_FragColor=vec4(0.08,0.72,1.0,core*0.72+halo*0.20); }"""
        return make("fallback orb",vertex,fragment,"aPosition")
    }

    private fun drawFallbackOrb(color:FloatArray) {
        if (fallbackProgram == 0) return // clear transparent frame is the final safe fallback
        GLES20.glUseProgram(fallbackProgram)
        GLES20.glUniform1f(uniform(fallbackProgram,"uScaleX"),aspectScaleX);GLES20.glUniform1f(uniform(fallbackProgram,"uScaleY"),aspectScaleY)
        val location=attribute(fallbackProgram,"aPosition")
        if (location < 0) return
        GLES20.glEnableVertexAttribArray(location)
        GLES20.glVertexAttribPointer(location,2,GLES20.GL_FLOAT,false,0,fallbackOrb)
        GLES20.glDrawArrays(GLES20.GL_POINTS,0,1)
        GLES20.glDisableVertexAttribArray(location)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }
}
