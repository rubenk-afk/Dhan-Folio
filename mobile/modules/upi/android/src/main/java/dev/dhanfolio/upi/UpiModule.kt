package dev.dhanfolio.upi

import android.content.Context
import android.content.Intent
import android.content.BroadcastReceiver
import android.provider.Settings
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object Queue {
  private fun prefs(c: Context) = c.getSharedPreferences("upi_queue", Context.MODE_PRIVATE)
  @Synchronized fun configure(c: Context, owner: String, sms: Boolean, notifications: Boolean) {
    val p = prefs(c)
    val edit = p.edit()
    if (p.getString("owner", "") != owner) edit.remove("events")
    edit.putString("owner",owner).putBoolean("sms",sms).putBoolean("notifications",notifications).apply()
  }
  @Synchronized fun capture(c: Context, text: String, source: String, kind: String) {
    val p=prefs(c)
    if (!p.getBoolean(kind,false) || p.getString("owner","").isNullOrEmpty()) return
    if (!text.contains("upi",true) || Regex("(?i)\\b(otp|pin|failed|pending|request|declined)\\b").containsMatchIn(text)) return
    val matches=Regex("(?i)(?:INR|Rs\\.?|₹)\\s*([0-9,]+(?:\\.[0-9]{1,2})?)").findAll(text).toList()
    if(matches.size!=1) return
    val amount=matches[0].groupValues[1].replace(",","").toBigDecimalOrNull() ?: return
    if(amount.signum()<=0 || amount.setScale(2).precision()>19) return
    val debit=Regex("(?i)\\b(paid|debited|sent)\\b").containsMatchIn(text)
    val credit=Regex("(?i)\\b(credited|received)\\b").containsMatchIn(text)
    val ref=Regex("(?i)(?:ref(?:erence)?|utr)(?:\\s*(?:no|id))?[: .-]*([A-Za-z0-9]{6,40})").find(text)?.groupValues?.get(1)
    val rows=JSONArray(p.getString("events","[]"))
    if(rows.length()>=200) return
    rows.put(JSONObject().put("clientEventId",UUID.randomUUID().toString())
      .put("amount",amount.setScale(2).toPlainString()).put("sourcePackage",source)
      .put("referenceId",ref ?: JSONObject.NULL).put("occurredAt",java.time.Instant.now().toString())
      .put("direction",if(debit && !credit) "DEBIT" else if(credit && !debit) "CREDIT" else "UNKNOWN"))
    p.edit().putString("events",rows.toString()).apply()
  }
  @Synchronized fun read(c: Context, owner: String): String {
    val p=prefs(c)
    return if(p.getString("owner","")==owner) p.getString("events","[]")!! else "[]"
  }
  @Synchronized fun ack(c: Context, owner: String, id: String) {
    val rows=JSONArray(read(c,owner)); val next=JSONArray()
    for(i in 0 until rows.length()) if(rows.getJSONObject(i).getString("clientEventId")!=id) next.put(rows.getJSONObject(i))
    if(prefs(c).getString("owner","")==owner) prefs(c).edit().putString("events",next.toString()).apply()
  }
}
class Alerts: NotificationListenerService() {
  override fun onNotificationPosted(sbn: StatusBarNotification) {
    if(sbn.packageName!="com.google.android.apps.nbu.paisa.user") return
    if(sbn.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY != 0) return
    val e=sbn.notification.extras
    val text=e.getCharSequence("android.bigText") ?: e.getCharSequence("android.text") ?: return
    Queue.capture(this,e.getCharSequence("android.title").toString()+" "+text,sbn.packageName,"notifications")
  }
}
class Messages: BroadcastReceiver() {
  override fun onReceive(c: Context, intent: Intent) {
    if(intent.action!=Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
    val text=Telephony.Sms.Intents.getMessagesFromIntent(intent).joinToString("") { it.messageBody ?: "" }
    Queue.capture(c,text,"android.sms","sms")
  }
}
class UpiModule: Module() {
  override fun definition() = ModuleDefinition {
    Name("UpiCapture")
    Function("configure") { owner: String, sms: Boolean, notifications: Boolean ->
      Queue.configure(appContext.reactContext!!,owner,sms,notifications)
    }
    Function("read") { owner: String -> Queue.read(appContext.reactContext!!,owner) }
    Function("ack") { owner: String, id: String -> Queue.ack(appContext.reactContext!!,owner,id) }
    Function("settings") {
      val c=appContext.reactContext!!
      c.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
  }
}
