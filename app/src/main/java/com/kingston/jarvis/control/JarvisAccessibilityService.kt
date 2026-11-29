package com.kingston.jarvis.control
import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.kingston.jarvis.security.SafetyPolicy
class JarvisAccessibilityService:AccessibilityService(){
 @Volatile private var blockedWindow=false
 override fun onAccessibilityEvent(event:AccessibilityEvent?){val pkg=event?.packageName?.toString()?:return;if(SafetyPolicy.isBlockedPackage(pkg)){blockedWindow=true;return};if(event.eventType==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)blockedWindow=false}
 override fun onInterrupt(){blockedWindow=true}
 fun safeTap(text:String):Boolean{if(blockedWindow||SafetyPolicy.isBlockedPackage(rootInActiveWindow?.packageName?.toString()))return false;val root=rootInActiveWindow?:return false;if(containsPassword(root))return false;val node=root.findAccessibilityNodeInfosByText(text).firstOrNull{it.isClickable&&it.isEnabled}?:return false;return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)}
 private fun containsPassword(n:AccessibilityNodeInfo):Boolean{if(n.isPassword||SafetyPolicy.isPasswordScreen(n.className,n.text))return true;for(i in 0 until n.childCount)if(n.getChild(i)?.let{containsPassword(it)}==true)return true;return false}
}
