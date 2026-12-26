/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class IndicPhoneticRomanizerTest {
    @Test
    fun `malayalam indrajaalam lyrics romanize naturally without icu gibberish`() {
        assertEquals("mozhikale nee", IndicPhoneticRomanizer.romanizeMalayalam("മൊഴികളേ നീ"))
        assertEquals("muriyaathe", IndicPhoneticRomanizer.romanizeMalayalam("മുറിയാതെ"))
        assertEquals("virayaathe", IndicPhoneticRomanizer.romanizeMalayalam("വിറയാതെ"))
        assertEquals("nirayupakuthiyel", IndicPhoneticRomanizer.romanizeMalayalam("നിറയുപകുതിയേൽ"))
    }

    @Test
    fun `malayalam decomposed split vowels samvruthokaram and conjuncts`() {
        // Decomposed NFD െ + ാ (mozhikale)
        assertEquals("mozhikale", IndicPhoneticRomanizer.romanizeMalayalam("മ\u0D46\u0D3Eഴികളേ"))
        // Word-final samvruthokaram vs silent chillu-like finals
        assertEquals("athu", IndicPhoneticRomanizer.romanizeMalayalam("അത്"))
        assertEquals("enthu", IndicPhoneticRomanizer.romanizeMalayalam("എന്ത്"))
        assertEquals("kandu", IndicPhoneticRomanizer.romanizeMalayalam("കണ്ട്"))
        assertEquals("nilkku", IndicPhoneticRomanizer.romanizeMalayalam("നിൽക്ക്"))
        assertEquals("avan", IndicPhoneticRomanizer.romanizeMalayalam("അവന്"))
        // Conjuncts and anusvara
        assertEquals("pranayam", IndicPhoneticRomanizer.romanizeMalayalam("പ്രണയം"))
        assertEquals("swapnam", IndicPhoneticRomanizer.romanizeMalayalam("സ്വപ്നം"))
        assertEquals("sangeetham", IndicPhoneticRomanizer.romanizeMalayalam("സംഗീതം"))
        assertEquals("santhosham", IndicPhoneticRomanizer.romanizeMalayalam("സന്തോഷം"))
        assertEquals("ambalam", IndicPhoneticRomanizer.romanizeMalayalam("അമ്പലം"))
        // Mixed English + punctuation preserved verbatim
        assertEquals("love cheyyoo!", IndicPhoneticRomanizer.romanizeMalayalam("love ചെയ്യൂ!"))
    }

    @Test
    fun `tamil tanglish contextual voicing and split vowels`() {
        assertEquals("kaadhal", IndicPhoneticRomanizer.romanizeTamil("காதல்"))
        assertEquals("tamizh", IndicPhoneticRomanizer.romanizeTamil("தமிழ்"))
        assertEquals("mazhai", IndicPhoneticRomanizer.romanizeTamil("மழை"))
        assertEquals("en usurula", IndicPhoneticRomanizer.romanizeTamil("என் உசுருல"))
        assertEquals("azhagu", IndicPhoneticRomanizer.romanizeTamil("அழகு"))
        assertEquals("anbu", IndicPhoneticRomanizer.romanizeTamil("அன்பு"))
        assertEquals("sollu", IndicPhoneticRomanizer.romanizeTamil("சொல்லு"))
        // Decomposed ெ + ா
        assertEquals("sollu", IndicPhoneticRomanizer.romanizeTamil("ச\u0BC6\u0BBEல்லு"))
    }

    @Test
    fun `hindi hinglish schwa deletion nukta and anusvara`() {
        assertEquals("dil", IndicPhoneticRomanizer.romanizeHindi("दिल"))
        assertEquals("kamal", IndicPhoneticRomanizer.romanizeHindi("कमल"))
        assertEquals("meri dhadkan", IndicPhoneticRomanizer.romanizeHindi("मेरी धड़कन"))
        assertEquals("pyaar", IndicPhoneticRomanizer.romanizeHindi("प्यार"))
        assertEquals("sapna", IndicPhoneticRomanizer.romanizeHindi("सपना"))
        assertEquals("kitna", IndicPhoneticRomanizer.romanizeHindi("कितना"))
        assertEquals("ladki", IndicPhoneticRomanizer.romanizeHindi("लड़की"))
        assertEquals("krishna", IndicPhoneticRomanizer.romanizeHindi("कृष्ण"))
        assertEquals("satya", IndicPhoneticRomanizer.romanizeHindi("सत्य"))
        assertEquals("na", IndicPhoneticRomanizer.romanizeHindi("न"))
        assertEquals("rang", IndicPhoneticRomanizer.romanizeHindi("रंग"))
        assertEquals("chaand", IndicPhoneticRomanizer.romanizeHindi("चाँद"))
        assertEquals("main", IndicPhoneticRomanizer.romanizeHindi("मैं"))
        assertEquals("zindagi", IndicPhoneticRomanizer.romanizeHindi("ज़िंदगी"))
    }

    @Test
    fun `telugu and kannada natural phonetics with crisp split vowels`() {
        assertEquals("konchem", IndicPhoneticRomanizer.romanizeTelugu("కొంచెం"))
        assertEquals("lokam", IndicPhoneticRomanizer.romanizeTelugu("లోకం"))
        assertEquals("prema", IndicPhoneticRomanizer.romanizeTelugu("ప్రేమ"))
        assertEquals("sangeetham", IndicPhoneticRomanizer.romanizeTelugu("సంగీతం"))

        assertEquals("modalu", IndicPhoneticRomanizer.romanizeKannada("ಮೊದಲು"))
        assertEquals("loka", IndicPhoneticRomanizer.romanizeKannada("ಲೋಕ"))
        assertEquals("kannada", IndicPhoneticRomanizer.romanizeKannada("ಕನ್ನಡ"))
        assertEquals("sangeetha", IndicPhoneticRomanizer.romanizeKannada("ಸಂಗೀತ"))
    }
}
