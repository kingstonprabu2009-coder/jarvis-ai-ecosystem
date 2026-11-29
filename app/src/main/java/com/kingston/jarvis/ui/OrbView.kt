package com.kingston.jarvis.ui
import android.content.Context
import android.opengl.GLSurfaceView
import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Random
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
class OrbView(context:Context):GLSurfaceView(context){
 private val r=OrbRenderer()
 init{setEGLContextClientVersion(2);setRenderer(r);renderMode=RENDERMODE_CONTINUOUSLY}
 fun setMode(m:Int){r.mode=m}
 override fun onTouchEvent(e:android.view.MotionEvent):Boolean{when(e.action){0->{r.pulse=1f;return true};1->{r.pulse=0f;return true};2->{r.drag+=e.x*.0002f;return true}};return true}
}
private class OrbRenderer:GLSurfaceView.Renderer{
 @Volatile var mode=0;@Volatile var pulse=0f;@Volatile var drag=0f
 private var program=0;private var ringProgram=0;private lateinit var particles:FloatBuffer;private lateinit var ring:FloatBuffer
 private val count=1800;private var angle=0f
 private val vertex="attribute vec3 aPos; uniform float uTime; uniform float uSize; varying float vGlow; void main(){float a=uTime*.12;float x=aPos.x*cos(a)-aPos.z*sin(a);float z=aPos.x*sin(a)+aPos.z*cos(a);float k=2.6/(2.6+z);gl_Position=vec4(x*k,aPos.y*k,z/4.0,1.0);gl_PointSize=uSize*k;vGlow=1.0-abs(aPos.y)*.18;}"
 private val fragment="precision mediump float;uniform vec4 uColor;varying float vGlow;void main(){vec2 p=gl_PointCoord-.5;float d=length(p);float a=smoothstep(.5,.05,d);gl_FragColor=vec4(uColor.rgb,uColor.a*a*vGlow);}"
 private val rv="attribute vec3 aPos;uniform float uTime;void main(){float a=uTime*.1;float x=aPos.x*cos(a)-aPos.z*sin(a);float z=aPos.x*sin(a)+aPos.z*cos(a);gl_Position=vec4(x,aPos.y,z/3.0,1.0);}"
 private val rf="precision mediump float;uniform vec4 uColor;void main(){gl_FragColor=uColor;}"
 override fun onSurfaceCreated(gl:GL10?,c:EGLConfig?){GLES20.glClearColor(.01f,.025f,.055f,1f);program=make(vertex,fragment);ringProgram=make(rv,rf);GLES20.glEnable(GLES20.GL_BLEND);GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE)
  val rand=Random(42);val a=FloatArray(count*3);for(i in 0 until count){val t=rand.nextFloat()*6.28318f;val z=rand.nextFloat()*2f-1f;val rr=sqrt(1-z*z);val rad=.72f+rand.nextFloat()*.34f;a[i*3]=cos(t)*rr*rad;a[i*3+1]=z*rad;a[i*3+2]=sin(t)*rr*rad};particles=buf(a)
  val q=FloatArray(720);for(i in 0 until 240){val t=i/239f*6.28318f;q[i*3]=cos(t)*.9f;q[i*3+1]=0f;q[i*3+2]=sin(t)*.9f};ring=buf(q)
 }
 override fun onSurfaceChanged(gl:GL10?,w:Int,h:Int){GLES20.glViewport(0,0,w,h)}
 override fun onDrawFrame(gl:GL10?){GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT);angle+=.016f
  val col=when(mode){1->floatArrayOf(0f,.85f,1f,.85f);2->floatArrayOf(.65f,.25f,1f,.9f);3->floatArrayOf(1f,.68f,.2f,.9f);4->floatArrayOf(1f,.1f,.18f,.9f);else->floatArrayOf(.08f,.65f,1f,.8f)}
  GLES20.glUseProgram(ringProgram);val ra=GLES20.glGetAttribLocation(ringProgram,"aPos");GLES20.glEnableVertexAttribArray(ra);GLES20.glVertexAttribPointer(ra,3,GLES20.GL_FLOAT,false,0,ring);GLES20.glUniform1f(GLES20.glGetUniformLocation(ringProgram,"uTime"),angle+drag);GLES20.glUniform4fv(GLES20.glGetUniformLocation(ringProgram,"uColor"),1,col,0);GLES20.glLineWidth(2f);GLES20.glDrawArrays(GLES20.GL_LINE_LOOP,0,240);GLES20.glDisableVertexAttribArray(ra)
  GLES20.glUseProgram(program);val pa=GLES20.glGetAttribLocation(program,"aPos");GLES20.glEnableVertexAttribArray(pa);GLES20.glVertexAttribPointer(pa,3,GLES20.GL_FLOAT,false,0,particles);GLES20.glUniform1f(GLES20.glGetUniformLocation(program,"uTime"),angle+drag);GLES20.glUniform1f(GLES20.glGetUniformLocation(program,"uSize"),2.2f+8f*pulse);GLES20.glUniform4fv(GLES20.glGetUniformLocation(program,"uColor"),1,col,0);GLES20.glDrawArrays(GLES20.GL_POINTS,0,count);GLES20.glDisableVertexAttribArray(pa);GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE_MINUS_SRC_ALPHA)
 }
 private fun buf(a:FloatArray)=ByteBuffer.allocateDirect(a.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply{put(a);position(0)}
 private fun sh(type:Int,src:String):Int{val s=GLES20.glCreateShader(type);GLES20.glShaderSource(s,src);GLES20.glCompileShader(s);return s}
 private fun make(v:String,f:String):Int{val p=GLES20.glCreateProgram();GLES20.glAttachShader(p,sh(GLES20.GL_VERTEX_SHADER,v));GLES20.glAttachShader(p,sh(GLES20.GL_FRAGMENT_SHADER,f));GLES20.glLinkProgram(p);return p}
}
