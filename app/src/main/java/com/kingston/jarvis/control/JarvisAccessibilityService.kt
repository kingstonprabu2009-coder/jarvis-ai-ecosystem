package com.kingston.jarvis.control
import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.KeyEvent
import android.graphics.Path
import android.accessibilityservice.GestureDescription
import android.os.Bundle
import android.os.Build
import android.os.SystemClock
import android.content.Intent
import android.view.accessibility.AccessibilityNodeInfo
import android.media.AudioManager
import android.provider.Settings
import com.kingston.jarvis.security.SafetyPolicy
import com.kingston.jarvis.agent.ScreenSnapshot
import com.kingston.jarvis.agent.ScreenSnapshotRef
import com.kingston.jarvis.agent.ScreenSnapshotFingerprint
import com.kingston.jarvis.media.CapCutScreenMapper
import com.kingston.jarvis.media.CapCutStepKind
import com.kingston.jarvis.media.CapCutVisibleScreen
import com.kingston.jarvis.media.CapCutOperatorLatencyStore
class JarvisAccessibilityService:AccessibilityService(){
 companion object { @Volatile var active:JarvisAccessibilityService?=null; private set }
 @Volatile private var blockedWindow=false
 @Volatile private var snapshotRevision=0L
 @Volatile private var lastExternalPackage:String?=null
 @Volatile private var lastExternalPackageAt:Long=0L
 private var cursorOverlay:JarvisCursorOverlay?=null
 enum class DashboardStep { FOUND, TARGET_TAPPED, NAVIGATION_TAPPED, NOT_FOUND, BLOCKED }
 override fun onServiceConnected(){super.onServiceConnected();active=this;cursorOverlay=JarvisCursorOverlay(this);com.kingston.jarvis.media.CapCutCoreRunner.onAccessibilityWindowChanged();com.kingston.jarvis.media.CapCutCoreRunner.resume(this);com.kingston.jarvis.control.HologramOverlayService.setSensitiveScreen(!isSafeWindow());if(com.kingston.jarvis.voice.LiveSessionRuntime.isActive&&cursorEnabledInSettings())setLiveCursorActive(true)}
 override fun onDestroy(){com.kingston.jarvis.control.HologramOverlayService.setSensitiveScreen(true);cursorOverlay?.hide();cursorOverlay=null;if(active===this)active=null;super.onDestroy()}
 /** Shows a short, non-interactive target marker using the system-owned accessibility overlay window. */
 private fun cursorEnabledInSettings():Boolean=getSharedPreferences("jarvis_settings_v1",MODE_PRIVATE).getBoolean("live_cursor_enabled",true)
 fun setLiveCursorActive(enabled:Boolean){
  val shouldShow=LiveCursorVisibilityPolicy.shouldKeepVisible(enabled,cursorEnabledInSettings(),isSafeWindow())
  if(!shouldShow){cursorOverlay?.hide();return}
  val dm=resources.displayMetrics
  cursorOverlay?.setLiveActive(true,dm.widthPixels/2,dm.heightPixels/2,"JARVIS LIVE")
 }
 fun showActionCursor(x:Int,y:Int,label:String="JARVIS"){
  val dm=resources.displayMetrics
  if(!LiveCursorVisibilityPolicy.canShowActionTarget(cursorEnabledInSettings(),isSafeWindow(),x,y,dm.widthPixels,dm.heightPixels))return
  cursorOverlay?.show(x,y,label)
 }
 private val heldVolumeKeys=mutableSetOf<Int>()
 override fun onAccessibilityEvent(event:AccessibilityEvent?){
  if(event?.eventType in setOf(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,AccessibilityEvent.TYPE_WINDOWS_CHANGED))com.kingston.jarvis.media.CapCutCoreRunner.onAccessibilityWindowChanged()
  val pkg=event?.packageName?.toString()?:return
  if(SafetyPolicy.isBlockedPackage(pkg)){
   blockedWindow=true
   com.kingston.jarvis.control.HologramOverlayService.setSensitiveScreen(true)
   cursorOverlay?.hide()
   lastExternalPackage=null
   lastExternalPackageAt=0L
   return
  }
  if(event.eventType==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED){
   blockedWindow=false
   if(pkg!=packageName){lastExternalPackage=pkg;lastExternalPackageAt=SystemClock.elapsedRealtime()}
   if(com.kingston.jarvis.voice.LiveSessionRuntime.isActive&&cursorEnabledInSettings())setLiveCursorActive(true)
  }
  val safeWindow=isSafeWindow()
  com.kingston.jarvis.control.HologramOverlayService.setSensitiveScreen(!safeWindow)
  if(!safeWindow)cursorOverlay?.hide()
  if(com.kingston.jarvis.control.WatchLearnStore.isActive(this)&&safeWindow){
   val root=rootInActiveWindow
   if(root!=null){val text=StringBuilder();collectText(root,text);com.kingston.jarvis.control.WatchLearnStore.captureVisibleText(this,text.toString(),event.eventType)}
  }
 }
 override fun onInterrupt(){blockedWindow=true;com.kingston.jarvis.control.HologramOverlayService.setSensitiveScreen(true);cursorOverlay?.hide()}
 override fun onUnbind(intent:Intent?):Boolean{cursorOverlay?.hide();cursorOverlay=null;if(active===this)active=null;return super.onUnbind(intent)}
 fun canControlCurrentWindow():Boolean=isSafeWindow()
 fun stopWatchLearn(){com.kingston.jarvis.media.CapCutCoreRunner.stopActive();com.kingston.jarvis.control.WatchLearnStore.stop(this)}
 /** Read-only CapCut accessibility snapshot; no screen is opened and no tap is performed. */
 /** Read-only node inventory. Refuses Private Mode and protected/non-CapCut windows. */
 fun createCapCutNodeDump():String{
  val prefs=getSharedPreferences("jarvis_settings_v1",MODE_PRIVATE)
  if(prefs.getBoolean("private_mode",false))return "PARKED: Private Mode active"
  val root=rootInActiveWindow?:return "PARKED: no active window"
  val pkg=root.packageName?.toString().orEmpty()
  if(!CapCutScreenMapper.isCapCut(pkg))return "PARKED: CapCut screen illa"
  val screen=capCutVisibleScreen()?:return "PARKED: screen read panna mudiyala"
  if(!CapCutScreenMapper.safeToContinue(screen)||!isSafeWindow())return "PARKED: protected screen"
  val rows=mutableListOf<String>()
  val flags=mutableMapOf("timeline_seek" to false,"speed_slider_range" to false,"enter_text_editable" to false,"tick_button" to false)
  fun clean(value:String):String{
   var v=value.replace(Regex("(?i)\\b[0-9]{4,8}\\b"),"[REDACTED_NUMBER]")
   v=v.replace(Regex("(?i)(otp|password|passcode|pin|account|card|upi|bank)(\\s*[:=-]?\\s*)[^,;|]{1,80}"),"$1$2[REDACTED]")
   v=v.replace(Regex("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}",RegexOption.IGNORE_CASE),"[REDACTED_EMAIL]")
   return v.replace(Regex("\\s+")," ").take(240)
  }
  fun walk(node:AccessibilityNodeInfo,path:String){
   if(!node.isVisibleToUser)return
   val text=clean(node.text?.toString().orEmpty())
   val desc=clean(node.contentDescription?.toString().orEmpty())
   val cls=node.className?.toString().orEmpty()
   val bounds=android.graphics.Rect().also{node.getBoundsInScreen(it)}
   val range=node.rangeInfo
   val rangeText=range?.let{"type=${it.type},min=${it.min},max=${it.max},current=${it.current}"}?:"none"
   rows += "#$path text=[$text] contentDescription=[$desc] className=[$cls] clickable=${node.isClickable} editable=${node.isEditable} password=${node.isPassword} bounds=[${bounds.left},${bounds.top},${bounds.right},${bounds.bottom}] scrollable=${node.isScrollable} enabled=${node.isEnabled} range=[$rangeText]"
   val label=(text+" "+desc).lowercase()
   if((cls.contains("seekbar",true)||range!=null)&&listOf("timeline","playhead","seek","position","progress").any{label.contains(it)})flags["timeline_seek"]=true
   if((cls.contains("seekbar",true)||range!=null)&&label.contains("speed"))flags["speed_slider_range"]=true
   if(node.isEditable&&(label.contains("enter text")||label.contains("text")))flags["enter_text_editable"]=true
   if(node.isClickable&&(label.contains("tick")||label.contains("check")||label.contains("done")||label=="✓"||label=="✔"))flags["tick_button"]=true
   for(i in 0 until node.childCount)node.getChild(i)?.let{walk(it,"$path.$i")}
  }
  walk(root,"0")
  if(!isSafeWindow()||rootInActiveWindow?.packageName?.toString()!=pkg)return "PARKED: screen changed during dump"
  val body=buildString{
   appendLine("JARVIS CapCut Accessibility Node Dump")
   appendLine("package=${clean(pkg)}")
   appendLine("created_at=${java.time.Instant.now()}")
   appendLine("READ_ONLY=true")
   appendLine("TARGET CHECKS (heuristic accessibility metadata only)")
   flags.forEach{(k,v)->appendLine("$k=${if(v)"IRUKKU" else "ILLA"}")}
   appendLine("NODES=${rows.size}")
   rows.forEach(::appendLine)
  }
  if(android.os.Build.VERSION.SDK_INT<29)return "PARKED: Downloads provider unsupported"
  return try{
   val values=android.content.ContentValues().apply{
    put(android.provider.MediaStore.Downloads.DISPLAY_NAME,"jarvis-capcut-node-dump-${System.currentTimeMillis()}.txt")
    put(android.provider.MediaStore.Downloads.MIME_TYPE,"text/plain")
    put(android.provider.MediaStore.Downloads.RELATIVE_PATH,android.os.Environment.DIRECTORY_DOWNLOADS+"/JARVIS")
   }
   val uri=contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,values)?:return "PARKED: Downloads file create aagala"
   contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use{it.write(body)}?:return "PARKED: file write aagala"
   "Dump ready: Downloads/JARVIS/${values.getAsString(android.provider.MediaStore.Downloads.DISPLAY_NAME)}; nodes=${rows.size}; "+flags.entries.joinToString { "${it.key}=${if(it.value)"IRUKKU" else "ILLA"}" }
  }catch(_:Exception){"PARKED: dump file save aagala"}
 }
 fun capCutVisibleScreen():CapCutVisibleScreen?{
  val root=rootInActiveWindow?:return null
  val pkg=root.packageName?.toString().orEmpty()
  if(!CapCutScreenMapper.isCapCut(pkg))return null
  val labels=mutableListOf<String>()
  val clickable=mutableListOf<AccessibilityNodeInfo>()
  collectVisibleLabels(root,labels,clickable)
  val protected=!isSafeWindow()||labels.any{label->
   val value=label.lowercase()
   listOf("payment","pay now","subscribe","purchase","bank","upi","otp","password","publish","post","delete").any{it in value}
  }
  return CapCutVisibleScreen(pkg,labels.distinct().take(300),clickable.map{nodeLabel(it)}.filter{it.isNotBlank()}.distinct().take(120),protected)
 }
 /** Tap only a unique, exact, currently-visible CapCut accessibility label. Never uses blind coordinates. */
 fun capCutEffectLibraryHint():String?{
  val screen=capCutVisibleScreen()?:return null
  return CapCutScreenMapper.effectLibraryFailureHint(screen.labels)
 }
 fun capCutTapOperation(kind:CapCutStepKind):Boolean{
  val started=SystemClock.elapsedRealtime()
  val screen=capCutVisibleScreen()
  if(screen==null||!CapCutScreenMapper.safeToContinue(screen)){
   CapCutOperatorLatencyStore(this).record(kind.name,SystemClock.elapsedRealtime()-started,false)
   return false
  }
  val target=CapCutScreenMapper.uniqueVisibleTarget(CapCutScreenMapper.operationCandidates(kind),screen.clickableLabels)
  val success=target!=null&&capCutTapVisibleLabel(target)
  CapCutOperatorLatencyStore(this).record(kind.name,SystemClock.elapsedRealtime()-started,success)
  return success
 }
 /** Exact-label action with read-before/read-after verification; no coordinates or ambiguous matching. */
 fun capCutTapAndVerify(kind:CapCutStepKind,label:String,expectedLabels:List<String>):com.kingston.jarvis.media.CapCutStepVerification {
  val started=SystemClock.elapsedRealtime()
  val before=capCutVisibleScreen()
  if(before==null||!CapCutScreenMapper.safeToContinue(before)){
   val elapsed=SystemClock.elapsedRealtime()-started
   CapCutOperatorLatencyStore(this).record(kind.name,elapsed,false)
   com.kingston.jarvis.media.CapCutLearnLogStore(this).record(kind,before?.labels.orEmpty(),"BLOCKED",elapsed)
   val fingerprint=before?.let{com.kingston.jarvis.media.CapCutScreenVerification.fingerprint(it)}.orEmpty()
   return com.kingston.jarvis.media.CapCutStepVerification(kind,com.kingston.jarvis.media.CapCutVerificationStatus.BLOCKED,fingerprint,fingerprint, emptyList(),emptyList(),elapsed)
  }
  val tapped=capCutTapVisibleLabel(label)
  val after=capCutVisibleScreen()
  val elapsed=SystemClock.elapsedRealtime()-started
  val result=if(!tapped||after==null){
   com.kingston.jarvis.media.CapCutStepVerification(kind,if(after==null)com.kingston.jarvis.media.CapCutVerificationStatus.BLOCKED else com.kingston.jarvis.media.CapCutVerificationStatus.FAILED,
    com.kingston.jarvis.media.CapCutScreenVerification.fingerprint(before),after?.let{com.kingston.jarvis.media.CapCutScreenVerification.fingerprint(it)}.orEmpty(),emptyList(),emptyList(),elapsed)
  }else com.kingston.jarvis.media.CapCutScreenVerification.verify(before,after,kind,expectedLabels,elapsed)
  CapCutOperatorLatencyStore(this).record(kind.name,elapsed,result.status==com.kingston.jarvis.media.CapCutVerificationStatus.SUCCESS)
  com.kingston.jarvis.media.CapCutLearnLogStore(this).record(kind,before.labels+after?.labels.orEmpty(),result.status.name,elapsed)
  return result
 }

 /** Export is the only action accepted here, and only after explicit voice/chat confirmation. */
 fun capCutConfirmExportAfterUserOk(gate:com.kingston.jarvis.media.CapCutExportGate):Boolean {
  val screen=capCutVisibleScreen()?:return false
  if(!CapCutScreenMapper.safeToContinue(screen))return false
  val exact=screen.clickableLabels.filter{it.trim().equals("Export",true)}.distinct().singleOrNull()?:return false
  if(!gate.consumeAuthorization())return false
  val result=capCutTapAndVerify(CapCutStepKind.SAVE_DRAFT,exact,listOf("Exporting","Preparing export","Resolution","Frame rate","Export"))
  return result.status==com.kingston.jarvis.media.CapCutVerificationStatus.SUCCESS
 }

 /** Unique exact visible CapCut label action used by CapCutCoreRunner; no coordinate fallback. */
 fun tapCapCutNodeByExactLabel(label:String):Boolean{
  if(label.isBlank()||label.length>80)return false
  val before=capCutVisibleScreen()?:return false
  if(!CapCutScreenMapper.safeToContinue(before))return false
  val root=rootInActiveWindow?:return false
  val matches=mutableListOf<AccessibilityNodeInfo>()
  fun visit(node:AccessibilityNodeInfo){
   if(!node.isVisibleToUser||!node.isEnabled||!node.isClickable||node.isPassword)return
   val text=node.text?.toString()?.trim().orEmpty()
   val desc=node.contentDescription?.toString()?.trim().orEmpty()
   if(text.equals(label,true)||desc.equals(label,true))matches+=node
   for(i in 0 until node.childCount)node.getChild(i)?.let{visit(it)}
  }
  visit(root)
  val target=matches.distinct().singleOrNull()?:return false
  if(!CapCutScreenMapper.safeToContinue(capCutVisibleScreen()?:return false))return false
  val accepted=target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
  val after=capCutVisibleScreen()
  return accepted&&after!=null&&CapCutScreenMapper.safeToContinue(after)
 }

 fun capCutTapVisibleLabel(label:String):Boolean{
  if(label.isBlank()||label.length>80)return false
  val screen=capCutVisibleScreen()?:return false
  if(!CapCutScreenMapper.safeToContinue(screen))return false
  val root=rootInActiveWindow?:return false
  val node=root.findAccessibilityNodeInfosByText(label).firstOrNull{candidate->
   candidate.isVisibleToUser&&candidate.isEnabled&&candidate.isClickable&&
    (candidate.text?.toString()?.trim().equals(label,true)||candidate.contentDescription?.toString()?.trim().equals(label,true))
  }?:return false
  if(!CapCutScreenMapper.safeToContinue(capCutVisibleScreen()?:return false))return false
  val bounds=android.graphics.Rect().also{node.getBoundsInScreen(it)}
  showActionCursor(bounds.centerX(),bounds.centerY(),"CapCut: ${label.take(20)}")
  val accepted=node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
  val after=capCutVisibleScreen()
  return accepted&&after!=null&&CapCutScreenMapper.safeToContinue(after)
 }
 private fun nodeLabel(node:AccessibilityNodeInfo):String{
  val text=node.text?.toString()?.trim().orEmpty()
  val description=node.contentDescription?.toString()?.trim().orEmpty()
  return if(text.isNotBlank())text else description
 }
 private fun collectVisibleLabels(node:AccessibilityNodeInfo,labels:MutableList<String>,clickable:MutableList<AccessibilityNodeInfo>){
  if(!node.isVisibleToUser||node.isPassword)return
  val label=nodeLabel(node)
  if(label.isNotBlank())labels+=label
  if(node.isEnabled&&node.isClickable&&label.isNotBlank())clickable+=node
  for(index in 0 until node.childCount)node.getChild(index)?.let{collectVisibleLabels(it,labels,clickable)}
 }
 /**
  * Captures a redacted immutable view of the current safe window.
  * The fingerprint is bound to package, window and visible/clickable labels.
  */
 fun captureAgentSnapshot():ScreenSnapshot?{
  if(!isSafeWindow())return null
  val root=rootInActiveWindow?:return null
  val pkg=root.packageName?.toString().orEmpty()
  val window=root.windowId
  val labels=mutableListOf<String>()
  val clickable=mutableListOf<String>()
  fun walk(node:AccessibilityNodeInfo){
   if(!node.isVisibleToUser||node.isPassword)return
   val label=nodeLabel(node).replace(Regex("\\s+")," ").trim().take(160)
   if(label.isNotBlank())labels+=label
   if(node.isEnabled&&node.isClickable&&label.isNotBlank())clickable+=label
   for(i in 0 until node.childCount)node.getChild(i)?.let(::walk)
  }
  walk(root)
  if(!isSafeWindow()||rootInActiveWindow?.packageName?.toString()!=pkg)return null
  val cleanLabels=labels.distinct().take(400)
  val cleanClickable=clickable.distinct().take(200)
  val fingerprint=ScreenSnapshotFingerprint.create(pkg,window,cleanLabels,cleanClickable)
  snapshotRevision+=1L
  return ScreenSnapshot(
   ScreenSnapshotRef(pkg,window,snapshotRevision,fingerprint,SystemClock.elapsedRealtime()),
   cleanLabels,cleanClickable
  )
 }

 /**
  * Executes only against the exact fresh snapshot supplied by the planner.
  * Rejects stale windows, changed content, ambiguous labels and protected screens.
  */
 fun tapAgentTargetIfFresh(expected:ScreenSnapshotRef,label:String,expectedPostconditionLabels:Set<String> = emptySet()):com.kingston.jarvis.agent.AgentTapOutcome{
  if(label.isBlank()||label.length>160||!expected.isUsable()||!isSafeWindow())return com.kingston.jarvis.agent.AgentTapOutcome.REJECTED
  val age=SystemClock.elapsedRealtime()-expected.capturedAtElapsedMs
  if(age !in 0L..5_000L)return com.kingston.jarvis.agent.AgentTapOutcome.REJECTED
  val before=captureAgentSnapshot()?:return com.kingston.jarvis.agent.AgentTapOutcome.REJECTED
  if(before.ref.packageName!=expected.packageName||before.ref.windowId!=expected.windowId||before.ref.fingerprint!=expected.fingerprint)return com.kingston.jarvis.agent.AgentTapOutcome.REJECTED
  val root=rootInActiveWindow?:return com.kingston.jarvis.agent.AgentTapOutcome.REJECTED
  val matches=mutableListOf<AccessibilityNodeInfo>()
  fun find(node:AccessibilityNodeInfo){
   if(!node.isVisibleToUser||!node.isEnabled||!node.isClickable||node.isPassword)return
   if(nodeLabel(node).trim().equals(label.trim(),true))matches+=node
   for(i in 0 until node.childCount)node.getChild(i)?.let(::find)
  }
  find(root)
  if(matches.size!=1||!isSafeWindow())return com.kingston.jarvis.agent.AgentTapOutcome.REJECTED
  val current=captureAgentSnapshot()?:return com.kingston.jarvis.agent.AgentTapOutcome.REJECTED
  if(current.ref.fingerprint!=expected.fingerprint)return com.kingston.jarvis.agent.AgentTapOutcome.REJECTED
  val freshRoot=rootInActiveWindow?:return com.kingston.jarvis.agent.AgentTapOutcome.REJECTED
  val freshMatches=mutableListOf<AccessibilityNodeInfo>()
  fun findFresh(node:AccessibilityNodeInfo){
   if(!node.isVisibleToUser||!node.isEnabled||!node.isClickable||node.isPassword)return
   if(nodeLabel(node).trim().equals(label.trim(),true))freshMatches+=node
   for(i in 0 until node.childCount)node.getChild(i)?.let(::findFresh)
  }
  findFresh(freshRoot)
  val target=freshMatches.singleOrNull()?:return com.kingston.jarvis.agent.AgentTapOutcome.REJECTED
  val targetBounds=android.graphics.Rect().also{target.getBoundsInScreen(it)}
  showActionCursor(targetBounds.centerX(),targetBounds.centerY(),"Tap: ${label.take(24)}")
  if(!target.performAction(AccessibilityNodeInfo.ACTION_CLICK))return com.kingston.jarvis.agent.AgentTapOutcome.REJECTED
  // Accessibility events may arrive just after ACTION_CLICK. Observe briefly without
  // treating the click acknowledgement itself as proof that the requested effect happened.
  repeat(4){
   SystemClock.sleep(60L)
   if(!isSafeWindow())return com.kingston.jarvis.agent.AgentTapOutcome.REJECTED
   val after=captureAgentSnapshot()
   if(after!=null){
    val checkpoint=com.kingston.jarvis.agent.ActionCheckpoint(
     actionId="tap:${label.take(48)}",
     packageName=expected.packageName,
     expectedAnyLabel=expectedPostconditionLabels,
     beforeFingerprint=expected.fingerprint,
     beforeRevision=expected.revision,
     beforeCapturedAtElapsedMs=expected.capturedAtElapsedMs
    )
    when(com.kingston.jarvis.agent.ActionPostconditionPolicy.verify(checkpoint,after)){
     com.kingston.jarvis.agent.PostconditionResult.VERIFIED -> return com.kingston.jarvis.agent.AgentTapOutcome.ACCEPTED_VISIBLE_CHANGE
     com.kingston.jarvis.agent.PostconditionResult.WRONG_PACKAGE,com.kingston.jarvis.agent.PostconditionResult.STALE_OR_INVALID -> return com.kingston.jarvis.agent.AgentTapOutcome.REJECTED
     com.kingston.jarvis.agent.PostconditionResult.NO_CHANGE -> Unit
    }
   }
  }
  val recovery=com.kingston.jarvis.agent.ActionPostconditionPolicy.recover(com.kingston.jarvis.agent.PostconditionResult.NO_CHANGE,com.kingston.jarvis.agent.ActionPostconditionPolicy.MAX_RECOVERY_ATTEMPTS)
  android.util.Log.w("JarvisAgent","postcondition=${recovery.reason} action=${label.take(32)}")
  return if(isSafeWindow())com.kingston.jarvis.agent.AgentTapOutcome.ACCEPTED_NO_VISIBLE_CHANGE else com.kingston.jarvis.agent.AgentTapOutcome.REJECTED
 }

 fun safeTap(text:String):Boolean{if(!isSafeWindow()||SafetyPolicy.isFinancialIntent(text)||SafetyPolicy.isRestrictedIntent(text)||SafetyPolicy.isPasswordScreen(null,text))return false;val root=rootInActiveWindow?:return false;val node=root.findAccessibilityNodeInfosByText(text).firstOrNull{it.isVisibleToUser&&it.isClickable&&it.isEnabled}?:return false;val bounds=android.graphics.Rect().also{node.getBoundsInScreen(it)};showActionCursor(bounds.centerX(),bounds.centerY(),"Tap: ${text.take(24)}");val accepted=node.performAction(AccessibilityNodeInfo.ACTION_CLICK);return accepted&&isSafeWindow()}
 fun readVisibleText():String{if(!isSafeWindow())return "Blocked: banking/payment or credential screen";val root=rootInActiveWindow?:return "No active screen";val out=StringBuilder();collectText(root,out);return out.toString().take(12000)}
 fun activePackageName():String?=if(isSafeWindow())rootInActiveWindow?.packageName?.toString() else null
 fun lastExternalPackageName():String?=if(isSafeWindow()&&SystemClock.elapsedRealtime()-lastExternalPackageAt in 0L..120_000L)lastExternalPackage?.takeIf{!SafetyPolicy.isBlockedPackage(it)} else null
 fun advanceDashboardNavigation():DashboardStep{
  if(!isSafeWindow())return DashboardStep.BLOCKED
  val root=rootInActiveWindow?:return DashboardStep.NOT_FOUND
  val clickable=mutableListOf<AccessibilityNodeInfo>();collectClickableText(root,clickable)
  fun label(node:AccessibilityNodeInfo)=(node.text?.toString()+" "+node.contentDescription?.toString()).trim()
  val target=clickable.firstOrNull{DashboardNavigationPolicy.isDashboardActionLabel(label(it))}
  if(target!=null)return if(target.performAction(AccessibilityNodeInfo.ACTION_CLICK)&&isSafeWindow())DashboardStep.TARGET_TAPPED else DashboardStep.BLOCKED
  val visible=StringBuilder();collectText(root,visible)
  if(DashboardNavigationPolicy.hasDashboardHeading(visible.toString()))return DashboardStep.FOUND
  val navigation=clickable.firstOrNull{DashboardNavigationPolicy.isNavigationLabel(label(it))}
  if(navigation!=null)return if(navigation.performAction(AccessibilityNodeInfo.ACTION_CLICK)&&isSafeWindow())DashboardStep.NAVIGATION_TAPPED else DashboardStep.BLOCKED
  return DashboardStep.NOT_FOUND
 }
 fun hasEditableSearchField():Boolean{if(!isSafeWindow())return false;val root=rootInActiveWindow?:return false;return findEditable(root)!=null}
 fun focusedEditableText():String?{if(!isSafeWindow())return null;val root=rootInActiveWindow?:return null;val field=root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?:return null;return if(field.isEditable&&!field.isPassword)field.text?.toString().orEmpty() else null}
 fun tapVisibleLabel(vararg labels:String):Boolean{if(!isSafeWindow())return false;val root=rootInActiveWindow?:return false;for(label in labels){val node=root.findAccessibilityNodeInfosByText(label).firstOrNull{it.isVisibleToUser&&it.isEnabled&&it.isClickable};if(node!=null){val bounds=android.graphics.Rect().also{node.getBoundsInScreen(it)};showActionCursor(bounds.centerX(),bounds.centerY(),"Tap: ${label.take(24)}");return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)&&isSafeWindow()}};return false}
 fun submitFocusedSearch():Boolean{
  if(!isSafeWindow())return false
  val root=rootInActiveWindow?:return false
  val field=root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?:return false
  if(!field.isEditable||field.isPassword)return false
  if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.R){
   return field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)&&isSafeWindow()
  }
  // API 26–29 has no ACTION_IME_ENTER. Use only an explicitly labelled visible
  // submit button; never tap an arbitrary node or pretend the query was submitted.
  val fallback=findImeSubmitAction(root,field)?:return false
  return fallback.performAction(AccessibilityNodeInfo.ACTION_CLICK)&&isSafeWindow()
 }
 private fun findImeSubmitAction(node:AccessibilityNodeInfo,field:AccessibilityNodeInfo):AccessibilityNodeInfo?{
  val label=(node.text?.toString()?:node.contentDescription?.toString()).orEmpty().trim().lowercase()
  val button=node.className?.toString()?.contains("button",true)==true
  if(node!==field&&node.isVisibleToUser&&node.isEnabled&&node.isClickable&&!node.isPassword&&label in setOf("search","go","enter","submit")&&(button||label!="search"))return node
  for(i in 0 until node.childCount){val child=node.getChild(i)?:continue;findImeSubmitAction(child,field)?.let{return it}}
  return null
 }
 fun tapFirstVideoResult(query:String):Boolean{if(!isSafeWindow())return false;val root=rootInActiveWindow?:return false;val nodes=mutableListOf<AccessibilityNodeInfo>();collectClickableText(root,nodes);val candidate=nodes.firstOrNull{node->val label=(node.text?.toString()+" "+node.contentDescription?.toString()).trim();label.length>=6&&!label.equals(query,true)&&!label.contains("search",true)&&!label.contains("shorts",true)&&!label.contains("subscriptions",true)&&!label.contains("home",true)}?:return false;val bounds=android.graphics.Rect().also{candidate.getBoundsInScreen(it)};showActionCursor(bounds.centerX(),bounds.centerY(),"Open result");return candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)&&isSafeWindow()}
 fun isPlaybackScreen():Boolean{if(!isSafeWindow())return false;val root=rootInActiveWindow?:return false;val out=StringBuilder();collectText(root,out);val text=out.toString().lowercase();return listOf("pause","video player","seek bar","more videos","playback speed").any{text.contains(it)}}
 fun searchResultsVisible(query:String):Boolean{if(!isSafeWindow())return false;val root=rootInActiveWindow?:return false;val out=StringBuilder();collectText(root,out);if(!out.toString().contains(query,true))return false;val clickable=mutableListOf<AccessibilityNodeInfo>();collectClickableText(root,clickable);return clickable.any{val label=(it.text?.toString()+" "+it.contentDescription?.toString()).trim();label.length>=8&&!label.contains("search",true)&&!label.contains("shorts",true)&&!label.contains("subscriptions",true)}}
 private fun findEditable(node:AccessibilityNodeInfo):AccessibilityNodeInfo?{if(node.isVisibleToUser&&node.isEnabled&&node.isEditable&&!node.isPassword)return node;for(i in 0 until node.childCount){val child=node.getChild(i)?:continue;findEditable(child)?.let{return it}};return null}
 private fun collectClickableText(node:AccessibilityNodeInfo,out:MutableList<AccessibilityNodeInfo>){if(node.isVisibleToUser&&node.isEnabled&&node.isClickable&&(node.text?.isNotBlank()==true||node.contentDescription?.isNotBlank()==true))out.add(node);for(i in 0 until node.childCount){val child=node.getChild(i)?:continue;collectClickableText(child,out)}}
 fun readDashboardSnapshot():String{
  if(!isSafeWindow())return "Blocked: banking/payment or credential screen"
  val root=rootInActiveWindow?:return "No active screen"
  val pkg=root.packageName?.toString().orEmpty()
  val first=collectVisibleSnapshot()?:return "Blocked: screen changed or became protected during dashboard read"
  val second=collectVisibleSnapshot()?:return "Blocked: screen changed or became protected during dashboard verification"
  if(first.first!=pkg||second.first!=pkg)return "Dashboard read not verified: the foreground app changed during the read. No numbers will be reported."
  if(first!=second)return "Dashboard read not verified: two accessibility reads differed. No numbers will be reported; repeat when the screen is stable."
  val stamp=java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
  return DashboardSnapshotFormatter.format(pkg,first.second,second.second,stamp)
 }
 private fun collectVisibleSnapshot():Pair<String,String>?{
  if(!isSafeWindow())return null
  val root=rootInActiveWindow?:return null
  val pkg=root.packageName?.toString().orEmpty()
  val out=StringBuilder()
  collectText(root,out)
  return pkg to out.toString().take(12000)
 }
 fun safeScroll(direction:String):Boolean{if(!isSafeWindow())return false;val root=rootInActiveWindow?:return false;val action=when(direction.lowercase()){ "forward","down"->AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;"backward","up"->AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;else->return false };val target=findScrollableNode(root)?:return false;if(!isSafeWindow())return false;val bounds=android.graphics.Rect().also{target.getBoundsInScreen(it)};if(!bounds.isEmpty)showActionCursor(bounds.centerX(),bounds.centerY(),"Scroll");val accepted=target.performAction(action);return accepted&&isSafeWindow()}
 fun safeType(text:String):Boolean{if(!isSafeWindow()||text.length>4000||SafetyPolicy.isFinancialIntent(text)||SafetyPolicy.isRestrictedIntent(text))return false;val root=rootInActiveWindow?:return false;val field=root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?:findEditable(root)?.also{it.performAction(AccessibilityNodeInfo.ACTION_FOCUS)}?:return false;if(!field.isEditable||field.isPassword)return false;val bounds=android.graphics.Rect().also{field.getBoundsInScreen(it)};showActionCursor(bounds.centerX(),bounds.centerY(),"Typing");val accepted=field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply{putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text)});return accepted&&isSafeWindow()}
 fun safeSwipe(x1:Float,y1:Float,x2:Float,y2:Float,durationMs:Long=350):Boolean{
  if(!isSafeWindow()||listOf(x1,y1,x2,y2).any{it !in 0f..1f})return false
  val w=resources.displayMetrics.widthPixels.toFloat();val h=resources.displayMetrics.heightPixels.toFloat()
  val path=Path().apply{moveTo(x1*w,y1*h);lineTo(x2*w,y2*h)}
  val duration=durationMs.coerceIn(100,1200)
  val stroke=GestureDescription.StrokeDescription(path,0,duration)
  val accepted=dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(),null,null)
  if(accepted&&cursorEnabledInSettings()&&isSafeWindow())cursorOverlay?.animateSwipe((x1*w).toInt(),(y1*h).toInt(),(x2*w).toInt(),(y2*h).toInt(),duration.toLong())
  else if(!isSafeWindow())cursorOverlay?.hide()
  return accepted
 }
 fun safeBack():Boolean{if(!isSafeWindow())return false;return performGlobalAction(GLOBAL_ACTION_BACK)}
 fun safeHome():Boolean{if(!isSafeWindow())return false;return performGlobalAction(GLOBAL_ACTION_HOME)}
 fun safeRecents():Boolean{if(!isSafeWindow())return false;return performGlobalAction(GLOBAL_ACTION_RECENTS)}
 fun safeMove(direction:String):Boolean{if(!isSafeWindow())return false;return when(direction.lowercase()){ "left"->safeSwipe(.72f,.5f,.28f,.5f);"right"->safeSwipe(.28f,.5f,.72f,.5f);"up"->safeSwipe(.5f,.76f,.5f,.24f);"down"->safeSwipe(.5f,.24f,.5f,.76f);else->false}}
 fun safeAdjustVolume(direction:String):Boolean{if(!isSafeWindow())return false;val audio=getSystemService(AUDIO_SERVICE) as AudioManager;when(direction){"up"->audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_RAISE,0);"down"->audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_LOWER,0);"mute"->audio.setStreamVolume(AudioManager.STREAM_MUSIC,0,0);else->return false};return true}
 fun safeSetBrightness(percent:Int):Boolean{if(!isSafeWindow()||percent !in 0..100||!Settings.System.canWrite(this))return false;return Settings.System.putInt(contentResolver,Settings.System.SCREEN_BRIGHTNESS,(percent*255)/100)}
 fun safeOpenApp(packageName:String):Boolean{if(!isSafeWindow()||SafetyPolicy.isBlockedPackage(packageName))return false;val launch=packageManager.getLaunchIntentForPackage(packageName)?:return false;launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);return try{startActivity(launch);true}catch(_:Exception){false}}
 private fun isSafeWindow():Boolean{if(blockedWindow)return false;val root=rootInActiveWindow?:return false;if(SafetyPolicy.isBlockedPackage(root.packageName?.toString())||containsProtectedScreen(root))return false;return true}
 private fun collectText(n:AccessibilityNodeInfo,out:StringBuilder){if(n.isPassword)return;val value=n.text?.toString()?.trim().orEmpty();if(value.isNotEmpty())out.append(value).append('\n');val desc=n.contentDescription?.toString()?.trim().orEmpty();if(desc.isNotEmpty()&&desc!=value)out.append(desc).append('\n');for(i in 0 until n.childCount)n.getChild(i)?.let{collectText(it,out)}}
 private fun findScrollableNode(n:AccessibilityNodeInfo):AccessibilityNodeInfo?{if(n.isVisibleToUser&&n.isScrollable&&n.isEnabled)return n;for(i in 0 until n.childCount){val child=n.getChild(i)?:continue;findScrollableNode(child)?.let{return it}};return null}
 override fun onKeyEvent(event:KeyEvent):Boolean{val key=event.keyCode;if(key!=KeyEvent.KEYCODE_VOLUME_UP&&key!=KeyEvent.KEYCODE_VOLUME_DOWN)return false;if(event.action==KeyEvent.ACTION_DOWN){heldVolumeKeys.add(key);if(heldVolumeKeys.contains(KeyEvent.KEYCODE_VOLUME_UP)&&heldVolumeKeys.contains(KeyEvent.KEYCODE_VOLUME_DOWN)){disableSelf();heldVolumeKeys.clear();return true}}else if(event.action==KeyEvent.ACTION_UP){heldVolumeKeys.remove(key)};return false}
 private fun containsProtectedScreen(n:AccessibilityNodeInfo):Boolean{if(n.isPassword||SafetyPolicy.isProtectedScreen(n.className,n.text,n.contentDescription))return true;for(i in 0 until n.childCount)if(n.getChild(i)?.let{containsProtectedScreen(it)}==true)return true;return false}
}
