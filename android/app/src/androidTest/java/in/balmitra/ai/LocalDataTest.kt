package `in`.balmitra.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.runBlocking
import `in`.balmitra.ai.data.LocalFailure
import `in`.balmitra.ai.media.ImageTools
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalDataTest {
    @Test fun repositoryPersistsQuizAndSeparatesProfiles()=runBlocking {
        val app=ApplicationProvider.getApplicationContext<BalMitraApp>();val repo=app.repository;repo.clearAll(false)
        val first=repo.newProfile(1,"hi","fox");val second=repo.newProfile(10,"mr","owl")
        val l1=repo.generate(first.id,"जल चक्र",stage={});val l2=repo.generate(second.id,"जलचक्र",stage={})
        assertEquals("hi",repo.content(l1).language);assertEquals("mr",repo.content(l2).language)
        assertNotEquals(repo.content(l1).sections[0].body,repo.content(l2).sections[0].body)
        val result=repo.score(l1.id,repo.content(l1).quiz.associate{it.id to it.correctOptionId});assertEquals(3,result);assertEquals(3,repo.dao.lesson(l1.id)?.score)
        val cached=repo.generate(first.id,"जल चक्र",stage={});assertEquals(l1.id,cached.id);assertEquals(l1.expiresAt,cached.expiresAt)
        repo.deleteProfile(first.id);assertNull(repo.dao.lesson(l1.id));assertNotNull(repo.getLesson(l2.id));repo.clearAll(false)
    }
    @Test fun clockRollbackBlocksCachedContent()=runBlocking {
        val repo=ApplicationProvider.getApplicationContext<BalMitraApp>().repository
        repo.preferences.edit{it[longPreferencesKey("lastClock")]=System.currentTimeMillis()+600000}
        try{repo.safeNow();fail("clock rollback should fail closed")}catch(e:LocalFailure){assertEquals("offline_clock",e.key)}finally{repo.clearAll(false)}
    }
    @Test fun imageEncodingIsBoundedAndRotatable(){
        val b=Bitmap.createBitmap(2500,1800,Bitmap.Config.ARGB_8888);b.eraseColor(android.graphics.Color.WHITE);val bytes=ImageTools.export(b);assertTrue(bytes.size<=2097152)
        val decoded=BitmapFactory.decodeByteArray(bytes,0,bytes.size);assertTrue(decoded.width<=1920);val rotated=ImageTools.rotate(decoded);assertEquals(decoded.width,rotated.height);assertEquals(decoded.height,rotated.width)
    }
}
