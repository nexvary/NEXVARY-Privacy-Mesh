package com.nexvary.privacymesh

import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class ContactDirectoryTest {
    private val ada = Contact("Ada","ID-One", 200, true)
    private val arabic = Contact("أَحـمد","ID-Two", 100, false)
    private val contacts = listOf(arabic,ada)

    @Test fun searchNeverFoldsIdentifiers() {
        val directory = ContactDirectory(contacts, Locale.forLanguageTag("ar"))
        assertEquals(listOf(ada),directory.find("aDa",true,false))
        assertEquals(listOf(arabic),directory.find("احمد",null,false))
        assertTrue(directory.find("احمد",true,true).isEmpty())
        assertEquals(listOf(ada),directory.find("ID-One",null,false))
        assertTrue(directory.find("id-one",null,false).isEmpty())
        assertEquals(listOf(ada,arabic),directory.find("",null,true))
    }

    @Test fun nameOrderAndNewestDiffer() {
        val bob = Contact("Bob","ID-Three",300,false)
        val directory = ContactDirectory(listOf(bob,ada),Locale.ENGLISH)
        assertEquals(listOf(ada,bob),directory.find("",null,false))
        assertEquals(listOf(bob,ada),directory.find("",null,true))
    }

    @Test fun changingIdInvalidatesTrust() {
        val renamed = ContactDirectory.proposed("own",contacts,"  A.  ",ada.id,ada)
        assertEquals(ada.copy(name="A."),renamed)
        val changed = ContactDirectory.proposed("own",contacts,ada.name,"ID-one",ada)
        assertFalse(changed.verified)
        assertEquals(ada.created,changed.created)
        assertTrue(ContactDirectory.nameConflict(contacts,changed,null))
        assertFalse(ContactDirectory.nameConflict(contacts,changed,ada))
        assertTrue(ContactDirectory.nameConflict(contacts,changed.copy(name="احمد"),ada))
    }

    @Test fun rejectDuplicateSelfAndInvalidValues() {
        for (id in listOf("own",arabic.id,"nexvary:identity:"+arabic.id,"new id")) {
            assertThrows(IllegalArgumentException::class.java) {
                ContactDirectory.proposed("own",contacts,ada.name,id,ada)
            }
        }
        for (name in listOf(" ","X\nY","\u202Ename","ـ")) {
            assertThrows(IllegalArgumentException::class.java) {
                ContactDirectory.proposed("own",contacts,name,"new-id",null)
            }
        }
    }

    @Test fun refuseStaleSelectionsAndRemoveById() {
        assertEquals(listOf(ada),ContactDirectory.remove(contacts,setOf(arabic.id)))
        assertTrue(ContactDirectory.remove(contacts,setOf(arabic.id,ada.id)).isEmpty())
        assertThrows(IllegalArgumentException::class.java) { ContactDirectory.remove(contacts,setOf(ada.id,"missing")) }
        assertThrows(IllegalArgumentException::class.java) { ContactDirectory.remove(contacts,emptySet()) }
        assertEquals(2,contacts.size)
    }

    @Test fun indexStressDoesNotRaiseStorageLimit() {
        for (size in listOf(250,500,1000,2500,5000)) {
            val rows = List(size) { Contact("Example مثال $it","test-$it",it.toLong(),it % 2 == 0) }
            val started = System.nanoTime()
            val index = ContactDirectory(rows,Locale.ENGLISH)
            assertEquals(rows.reversed(),index.find("EXAMPLE مثال",null,true))
            assertEquals(rows.filter { it.verified }.toSet(),index.find("مثال",true,false).toSet())
            println("Directory rows=$size index + two queries ns=" + (System.nanoTime()-started))
            assertThrows(IllegalArgumentException::class.java) {
                ContactDirectory.proposed("own",rows,"new","new-id",null)
            }
            if (size > 250) assertThrows(IllegalArgumentException::class.java) {
                Backup.validate(Snapshot("own",rows))
            }
        }
    }

    @Test fun completePrintMatchesLegacyPrefix() {
        val print = ContactDirectory.fullPrint(ada.id).replace(" ","")
        assertEquals(64,print.length)
        assertEquals(Backup.fingerprint(ada.id).replace(":",""), print.take(12))
    }
}
