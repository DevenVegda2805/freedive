package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConversionsTest {
    @Test fun selectedQuantitiesGetAnExplicitCounterpartOnlyInTheSelectionMenu() {
        for ((quantity, target) in listOf(
            "5 miles" to "km", "5公里" to "mi", "6 ft" to "m", "2米" to "ft",
            "1 in" to "cm", "10厘米" to "in", "5 pounds" to "kg", "2公斤" to "lb",
            "60 mph" to "km/h", "90 km/h" to "mph", "72°F" to "°C", "0摄氏度" to "°F"
        )) {
            val expected = requireNotNull(convertUnits("$quantity to $target"))
            assertEquals(quantity, expected, convertSelectedUnits(quantity))
            assertNull(quantity, convertUnits(quantity))
        }
        assertEquals("5 mi = 8046.72 m", convertSelectedUnits("5 miles to m"))
        for (invalid in listOf("5", "5 gallons", "5 miles then open Camera", "2 kg or 4 kg", "-1 kg")) {
            assertNull(invalid, convertSelectedUnits(invalid))
        }
    }

    private fun answer(expected: String, vararg requests: String) {
        for (request in requests) assertEquals(request, expected, convertUnits(request))
    }

    @Test fun usesInternationalLengthUnitsAndFlagsRounding() {
        answer("5 mi = 8.04672 km", "Convert 5 miles to km", "请把5英里换算成公里")
        answer("10 km ≈ 6.21371 mi", "10 km in miles", "What is 10 kilometres in miles?")
        answer("5 km ≈ 3.10686 mi", "把5公里换成英里", "5千米等于多少英里？")
        answer("1 in = 2.54 cm", "1 in to cm", "1 inch in centimetres")
        answer("1 yd = 3 ft", "1 yard in feet")
        answer("0.5 m = 500 mm", ".5 m in mm")
    }

    @Test fun combinesFeetAndInchesAndCarriesRoundedInches() {
        answer("5 ft 8 in = 172.72 cm", "5 ft 8 in to cm", "5'8\" to cm", "5英尺8英寸转厘米")
        answer("5 ft 8.5 in = 173.99 cm", "5 feet 8.5 inches in centimeters")
        answer("175 cm ≈ 5 ft 8.9 in", "175 cm to feet and inches", "175厘米换成英尺和英寸")
        answer("182.88 cm = 6 ft 0 in", "182.88 cm to ft in")
        answer("71.999 in ≈ 6 ft 0 in", "71.999 inches to feet and inches")
    }

    @Test fun avoidsDoubleRoundingAcrossFootBoundaries() {
        answer("30.467299 cm ≈ 0 ft 11.99 in", "30.467299 cm to feet and inches")
        answer("30.4673 cm ≈ 1 ft 0 in", "30.4673 cm to feet and inches")
    }

    @Test fun respectsAbsoluteZeroAndOffsets() {
        answer("72 °F ≈ 22.2222 °C", "72 F to C", "72华氏度转摄氏度", "72 °F in Celsius")
        answer("-40 °C = -40 °F", "-40 Celsius to Fahrenheit")
        answer("0 °C = 273.15 K", "-0 ℃ to K")
        answer("0 K = -459.67 °F", "0 kelvin to °F")
        answer("-273.15 °C = 0 K", "-273.15°C in kelvin")
        answer("-459.67 °F = 0 K", "-459.67°F to K")
        answer("32.000001 °F ≈ 0.000000555556 °C", "32.000001F to C")
    }

    @Test fun keepsLiquidMeasuresDistinctFromMass() {
        answer("1 L = 1000 mL", "1 litre to ml", "1升转毫升")
        answer("1 m³ = 1000 L", "1立方米转升")
        answer("1 cm³ = 1 mL", "1 cc in ml")
        answer("1 US qt = 2 US pt", "1 US quart to US pints")
        answer("1 imp qt = 2 imp pt", "1 imperial quart in UK pints")
        answer("1 US gal = 3.785411784 L", "1 US gallon in liters", "1美制加仑转升")
        answer("1 imp gal = 4.54609 L", "1 imperial gallon to L", "1英制加仑换成升")
        answer("1 US cup = 8 US fl oz", "1 us cup to us fluid ounces")
        answer("1 imp gal = 160 imp fl oz", "1 UK gallon in imperial fluid ounces")
        answer("1 lb = 453.59237 g", "1 pound to grams", "1磅换算成克")
        answer("16 oz = 1 lb", "16 ounces in pounds")
        answer("1 t = 1000 kg", "1 tonne in kg")
        answer("1 st = 14 lb", "1 stone in pounds")
        answer("1 kg ≈ 2.20462 lb", "1公斤转磅")
    }

    @Test fun handlesSpeedAndUnambiguousStorageSymbols() {
        answer("60 mph = 96.56064 km/h", "60 mph to km/h", "60英里每小时转公里每小时")
        answer("36 km/h = 10 m/s", "36 kph to m/s", "36公里/小时换成米/秒")
        answer("1 GB = 1000 MB", "1 GB to MB", "1吉字节转兆字节")
        answer("1 GiB = 1024 MiB", "1GiB in MiB")
        answer("1 TiB = 1099511627776 B", "1 tebibyte to bytes")
        answer("8 bit = 1 B", "8 bits to bytes", "8比特转字节")
        answer("8 kbit = 1 kB", "8 kilobits in KB")
        answer("1 Tb = 125 GB", "1 terabit to GB")
        answer("1 Mb = 0.125 MB", "1 Mb in MB")
        answer("1 B ≈ 0.000000000931323 GiB", "1 byte to GiB")
    }

    @Test fun respectsCaseSensitivePrefixes() {
        assertNull(convertUnits("1 ML to L"))
        assertNull(convertUnits("1 Mg to g"))
        answer("1 mL = 0.001 L", "1 mL to L")
        answer("1 mg = 0.001 g", "1 mg in g")
        answer("1 GB = 8 Gb", "1 GB in Gb")
    }

    @Test fun rejectsUnsupportedAmbiguousAndChainedRequests() {
        for (input in listOf(
            "", "km to m", "convert 3", "go 5 miles to km", "don't convert 1 m to km",
            "1.2.3 km to m", "1e8 kg to g", "1,500 cm to ft", "NaN F to C",
            "-1 K to C", "-273.15001C to F", "-459.68F to K", "-1 kg to g",
            "5 ft 12 in to m", "5 ft -1 in to cm", "5.5 ft 1 in to cm", "5 ft 8 kg to g",
            "1 gallon to L", "3 cups in ml", "1 fluid ounce to ml", "1 斤转克", "1 gb to MB",
            "3 kg to cm", "1 oz to mL", "10MB to mph", "1m to s", "1kg to ft in",
            "2 km to miles then open maps", "1米转厘米并发送", "1米转厘米转公里",
            "1 km\nto m", "1 km to m\u0000", "1 m to кm", "9".repeat(200) + " kg to lb"
        )) assertNull(input, convertUnits(input))
    }
}
