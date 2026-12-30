package com.revanss.app.analysis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
class ScanToTranslationMemoryMapperTest {
 @Test fun exactLocaleAndTranslatableOnly(){
  val m=ScanManifest(resources=listOf(r("res-title",null,"Default"),r("res-title","en","English"),r("res-title","tr","Turkish"),r("res-internal",null,"Internal",false)),sourceStrings=emptyList())
  val result=ScanToTranslationMemoryMapper.map(m,"en","tr")
  assertEquals(1,result.resourceSegments);assertEquals("English",result.segments.single().sourceText)
  assertEquals(TranslationMemoryEngine.Status.DRAFT,result.segments.single().status);assertEquals("",result.segments.single().targetText)
 }
 @Test fun defaultFallback(){
  val m=ScanManifest(resources=listOf(r("res-default",null,"Default")),sourceStrings=emptyList())
  val result=ScanToTranslationMemoryMapper.map(m,"en-US","tr")
  assertEquals("Default",result.segments.single().sourceText);assertEquals("en-US",result.segments.single().sourceLocale)
 }
 @Test fun hardcodedFilterAndPlaceholder(){
  val token="%1"+'$'+"s"
  val m=ScanManifest(resources=emptyList(),sourceStrings=listOf(
   ScanManifest.SourceStringItem("src-good","Main.kt",12,"Compose Text","Hello $token","HIGH","TRANSLATABLE","UI",listOf(token)),
   ScanManifest.SourceStringItem("src-tech","Main.kt",13,"setText call","https://example.com","HIGH","TECHNICAL","URL")
  ))
  val result=ScanToTranslationMemoryMapper.map(m,"en","tr")
  assertEquals(1,result.hardcodedSegments);assertEquals(token,result.segments.single().placeholderSignature)
  assertEquals("HARDCODED_SCAN:Main.kt:12",result.segments.single().provenance)
 }
 @Test fun stableIdsAndOptionalHardcoded(){
  val m=ScanManifest(resources=listOf(r("res-one",null,"Play")),sourceStrings=listOf(ScanManifest.SourceStringItem("src-one","Screen.kt",1,"Compose Text","Play","HIGH","TRANSLATABLE","UI")))
  val a=ScanToTranslationMemoryMapper.map(m,"en","tr",false);val b=ScanToTranslationMemoryMapper.map(m,"en","tr",false)
  assertEquals(a.segments.map{it.id},b.segments.map{it.id});assertEquals(1,a.segments.size)
  assertFalse(a.segments.any{it.provenance.startsWith("HARDCODED_SCAN:")})
 }
 @Test fun pluralQuantitySegmentsRemainUniqueWithSharedResourceId(){
  val m=ScanManifest(resources=listOf(
   r("res-coins",null,"%d coin").copy(kind="PLURAL",quantity="one"),
   r("res-coins",null,"%d coins").copy(kind="PLURAL",quantity="other")
  ),sourceStrings=emptyList())
  val result=ScanToTranslationMemoryMapper.map(m,"en","tr")
  assertEquals(2,result.resourceSegments)
  assertEquals(1,result.segments.map{it.resourceId}.distinct().size)
  assertEquals(2,result.segments.map{it.id}.distinct().size)
  assertEquals(setOf("one","other"),result.segments.map{it.contextKey.substringAfterLast(":")}.toSet())
 }
 @Test fun rejectsSameLocale(){
  try{ScanToTranslationMemoryMapper.map(ScanManifest(resources = emptyList(), sourceStrings = emptyList()),"en","en");throw AssertionError("expected invalid pair")}
  catch(e:IllegalArgumentException){assertTrue(e.message.orEmpty().contains("locale"))}
 }
 private fun r(id:String,locale:String?,value:String,translatable:Boolean=true)=ScanManifest.ResourceItem(id,"values/strings.xml",locale,"title","STRING",value,translatable,true,null,false,emptyList())
}
