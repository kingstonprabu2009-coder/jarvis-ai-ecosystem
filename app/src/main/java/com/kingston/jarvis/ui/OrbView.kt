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
 private var lastX=0f
 init{setEGLContextClientVersion(2);setRenderer(r);renderMode=RENDERMODE_CONTINUOUSLY}
 fun setMode(m:Int){r.mode=m}
 override fun onTouchEvent(e:android.view.MotionEvent):Boolean{when(e.action){android.view.MotionEvent.ACTION_DOWN->{lastX=e.x;r.pulse=1f;return true};android.view.MotionEvent.ACTION_UP,android.view.MotionEvent.ACTION_CANCEL->{r.pulse=0f;return true};android.view.MotionEvent.ACTION_MOVE->{r.drag+=(e.x-lastX)*.004f;lastX=e.x;return true}};return true}
}
private class OrbRenderer:GLSurfaceView.Renderer{
 @Volatile var mode=0;@Volatile var pulse=0f;@Volatile var drag=0f
 private var program=0;private var ringProgram=0;private var sphereProgram=0;private lateinit var particles:FloatBuffer;private lateinit var rings:List<FloatBuffer>;private lateinit var sphere:FloatBuffer;private var sphereVertices=0
 private val count=1800;private var angle=0f
 private val vertex="attribute vec3 aPos; uniform float uTime; uniform float uSize; varying float vGlow; void main(){float a=uTime*.12;float x=aPos.x*cos(a)-aPos.z*sin(a);float z=aPos.x*sin(a)+aPos.z*cos(a);float k=2.6/(2.6+z);gl_Position=vec4(x*k,aPos.y*k,z/4.0,1.0);gl_PointSize=uSize*k;vGlow=1.0-abs(aPos.y)*.18;}"
 private val fragment="precision mediump float;uniform vec4 uColor;varying float vGlow;void main(){vec2 p=gl_PointCoord-.5;float d=length(p);float a=smoothstep(.5,.05,d);gl_FragColor=vec4(uColor.rgb,uColor.a*a*vGlow);}"
 private val rv="attribute vec3 aPos;uniform float uTime;uniform float uTilt;uniform float uRadius;void main(){float a=uTime*.08;float x=aPos.x*cos(a)-aPos.z*sin(a);float z=aPos.x*sin(a)+aPos.z*cos(a);float y=aPos.y*cos(uTilt)-z*sin(uTilt);float zz=aPos.y*sin(uTilt)+z*cos(uTilt);gl_Position=vec4(x*uRadius*1.65,y*uRadius*1.65,zz*uRadius/3.0,1.0);}"
 private val rf="precision mediump float;uniform vec4 uColor;void main(){gl_FragColor=uColor;}"
 private val sv="attribute vec3 aPos;uniform float uTime;varying vec3 vNormal;varying vec3 vPos;void main(){float a=uTime*.08;float x=aPos.x*cos(a)-aPos.z*sin(a);float z=aPos.x*sin(a)+aPos.z*cos(a);vNormal=normalize(vec3(x,aPos.y,z));vPos=vec3(x,aPos.y,z);gl_Position=vec4(x*1.25,aPos.y*1.25,z/3.0,1.0);}"
 private val sf="precision mediump float;varying vec3 vNormal;varying vec3 vPos;uniform vec4 uColor;void main(){float fres=pow(1.0-abs(normalize(vNormal).z),2.0);float core=exp(-dot(vPos,vPos)*4.0);float a=0.10+fres*.48+core*.24;vec3 c=mix(uColor.rgb,vec3(.15,.95,1.0),clamp(fres+core,0.0,1.0));gl_FragColor=vec4(c,a);}"
 override fun onSurfaceCreated(gl:GL10?,c:EGLConfig?){GLES20.glClearColor(.01f,.025f,.055f,1f);program=make(vertex,fragment);ringProgram=make(rv,rf);sphereProgram=make(sv,sf);GLES20.glEnable(GLES20.GL_BLEND);GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE)
  val rand=Random(42);val a=FloatArray(count*3);for(i in 0 until count){val t=rand.nextFloat()*6.28318f;val z=rand.nextFloat()*2f-1f;val rr=sqrt(1-z*z);val rad=.72f+rand.nextFloat()*.34f;a[i*3]=cos(t)*rr*rad;a[i*3+1]=z*rad;a[i*3+2]=sin(t)*rr*rad};particles=buf(a)
  rings=(0..2).map{idx->val q=FloatArray(720);for(i in 0 until 240){val t=i/239f*6.28318f;q[i*3]=cos(t);q[i*3+1]=0f;q[i*3+2]=sin(t)};buf(q)}
  val lat=18;val lon=36;val mesh=ArrayList<Float>();for(y in 0 until lat){val p0=Math.PI*y/lat;val p1=Math.PI*(y+1)/lat;for(x in 0 until lon){val t0=2*Math.PI*x/lon;val t1=2*Math.PI*(x+1)/lon;val a=point(p0,t0);val b=point(p1,t0);val c=point(p1,t1);val d=point(p0,t1);mesh.addAll(a);mesh.addAll(b);mesh.addAll(c);mesh.addAll(a);mesh.addAll(c);mesh.addAll(d)}};sphereVertices=mesh.size/3;sphere=buf(mesh.toFloatArray())
 }
 override fun onSurfaceChanged(gl:GL10?,w:Int,h:Int){GLES20.glViewport(0,0,w,h)}
 override fun onDrawFrame(gl:GL10?){GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT);angle+=.016f
  val col=when(mode){1->floatArrayOf(0f,.85f,1f,.85f);2->floatArrayOf(.65f,.25f,1f,.9f);3->floatArrayOf(1f,.68f,.2f,.9f);4->floatArrayOf(1f,.1f,.18f,.9f);else->floatArrayOf(.08f,.65f,1f,.8f)}
  GLES20.glUseProgram(sphereProgram);val sa=GLES20.glGetAttribLocation(sphereProgram,"aPos");GLES20.glEnableVertexAttribArray(sa);GLES20.glVertexAttribPointer(sa,3,GLES20.GL_FLOAT,false,0,sphere);GLES20.glUniform1f(GLES20.glGetUniformLocation(sphereProgram,"uTime"),angle+drag);GLES20.glUniform4fv(GLES20.glGetUniformLocation(sphereProgram,"uColor"),1,col,0);GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,sphereVertices);GLES20.glDisableVertexAttribArray(sa)
  GLES20.glUseProgram(ringProgram);val ra=GLES20.glGetAttribLocation(ringProgram,"aPos");GLES20.glEnableVertexAttribArray(ra);GLES20.glUniform4fv(GLES20.glGetUniformLocation(ringProgram,"uColor"),1,col,0);GLES20.glUniform1f(GLES20.glGetUniformLocation(ringProgram,"uTime"),angle+drag);GLES20.glLineWidth(2f);rings.forEachIndexed{idx,rb->GLES20.glVertexAttribPointer(ra,3,GLES20.GL_FLOAT,false,0,rb);GLES20.glUniform1f(GLES20.glGetUniformLocation(ringProgram,"uTilt"),floatArrayOf(.15f,.82f,1.45f)[idx]);GLES20.glUniform1f(GLES20.glGetUniformLocation(ringProgram,"uRadius"),floatArrayOf(.76f,.94f,1.10f)[idx]);GLES20.glDrawArrays(GLES20.GL_LINE_LOOP,0,240)};GLES20.glDisableVertexAttribArray(ra)
  GLES20.glUseProgram(program);val pa=GLES20.glGetAttribLocation(program,"aPos");GLES20.glEnableVertexAttribArray(pa);GLES20.glVertexAttribPointer(pa,3,GLES20.GL_FLOAT,false,0,particles);GLES20.glUniform1f(GLES20.glGetUniformLocation(program,"uTime"),angle+drag);GLES20.glUniform1f(GLES20.glGetUniformLocation(program,"uSize"),2.2f+8f*pulse);GLES20.glUniform4fv(GLES20.glGetUniformLocation(program,"uColor"),1,col,0);GLES20.glDrawArrays(GLES20.GL_POINTS,0,count);GLES20.glDisableVertexAttribArray(pa);GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE_MINUS_SRC_ALPHA)
 }
 private fun point(p:Double,t:Double):List<Float>{val sp=kotlin.math.sin(p);return listOf((sp*kotlin.math.cos(t)).toFloat(),kotlin.math.cos(p).toFloat(),(sp*kotlin.math.sin(t)).toFloat())}
 private fun buf(a:FloatArray)=ByteBuffer.allocateDirect(a.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply{put(a);position(0)}
 private fun sh(type:Int,src:String):Int{val s=GLES20.glCreateShader(type);GLES20.glShaderSource(s,src);GLES20.glCompileShader(s);return s}
 private fun make(v:String,f:String):Int{val p=GLES20.glCreateProgram();GLES20.glAttachShader(p,sh(GLES20.GL_VERTEX_SHADER,v));GLES20.glAttachShader(p,sh(GLES20.GL_FRAGMENT_SHADER,f));GLES20.glLinkProgram(p);return p}
}
