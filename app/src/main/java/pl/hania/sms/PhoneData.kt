package pl.hania.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Telephony

data class Sms(val address: String, val body: String, val date: Long, val read: Boolean)
data class Contact(val name: String, val numbers: Set<String>)
data class CallEntry(val number: String, val cachedName: String?, val date: Long, val type: Int)

/** Dostęp do SMS-ów, kontaktów i rejestru połączeń. */
class PhoneData(private val ctx: Context) {

    fun granted(perm: String) = ctx.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED

    private var contactsCache: List<Contact>? = null

    fun inbox(limit: Int = 300): List<Sms> {
        if (!granted(Manifest.permission.READ_SMS)) return emptyList()
        val out = ArrayList<Sms>()
        ctx.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.READ),
            null, null, Telephony.Sms.DEFAULT_SORT_ORDER
        )?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                out.add(Sms(c.getString(0) ?: "", c.getString(1) ?: "", c.getLong(2), c.getInt(3) == 1))
            }
        }
        return out
    }

    fun contacts(): List<Contact> {
        contactsCache?.let { return it }
        if (!granted(Manifest.permission.READ_CONTACTS)) return emptyList()
        val map = LinkedHashMap<String, MutableSet<String>>()
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(0) ?: continue
                val num = c.getString(1) ?: continue
                map.getOrPut(name) { mutableSetOf() }.add(num)
            }
        }
        return map.map { Contact(it.key, it.value) }.also { contactsCache = it }
    }

    fun recentCalls(limit: Int = 4): List<CallEntry> {
        if (!granted(Manifest.permission.READ_CALL_LOG)) return emptyList()
        val out = ArrayList<CallEntry>()
        ctx.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DATE, CallLog.Calls.TYPE),
            null, null, CallLog.Calls.DEFAULT_SORT_ORDER
        )?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                val type = c.getInt(3)
                if (type == CallLog.Calls.INCOMING_TYPE || type == CallLog.Calls.MISSED_TYPE || type == CallLog.Calls.REJECTED_TYPE) {
                    out.add(CallEntry(c.getString(0) ?: "", c.getString(1), c.getLong(2), type))
                }
            }
        }
        return out
    }

    /** Nazwa nadawcy do przeczytania na głos. */
    fun nameFor(address: String): String {
        val key = key(address)
        if (key.length >= 6) {
            contacts().firstOrNull { c -> c.numbers.any { key(it) == key } }?.let { return it.name }
        }
        return if (address.any { it.isLetter() }) address else spokenNumber(address)
    }

    companion object {
        /** Ostatnie 9 cyfr – porównanie +48 601… z 601… */
        fun key(number: String) = number.filter { it.isDigit() }.takeLast(9)

        fun isDialable(address: String) = !address.any { it.isLetter() } && address.count { it.isDigit() } >= 6

        fun spokenNumber(number: String): String {
            val d = number.filter { it.isDigit() }.takeLast(9)
            if (d.isEmpty()) return "nieznany numer"
            return "numer " + d.chunked(3).joinToString(", ") { it.toCharArray().joinToString(" ") }
        }
    }
}
