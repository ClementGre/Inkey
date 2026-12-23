package io.github.clementgre.inkey.core

import kotlin.test.Test
import kotlin.test.assertEquals

class SpokenNumbersTest {
    private fun check(vararg cases: Pair<String, String>) {
        val wrong = cases.mapNotNull { (said, written) -> SpokenNumbers.toDigits(said).takeIf { it != written }?.let { "$said => $it, not $written" } }
        assertEquals(emptyList(), wrong)
    }

    private fun unchanged(vararg texts: String) = check(*texts.map { it to it }.toTypedArray())

    @Test fun frenchTimes() = check(
        "On se voit à quinze heures trente." to "On se voit à 15h30.",
        "Rendez-vous à vingt heures." to "Rendez-vous à 20h.",
        "à huit heures et demie" to "à 8h30",
        "à neuf heures moins le quart" to "à 8h45",
        "à midi et demi" to "à 12h30",
        "à dix heures cinq" to "à 10h05",
        "à vingt et une heures quinze" to "à 21h15",
        "Il est une heure et quart" to "Il est 1h15",
        "à 15 heures trente" to "à 15h30",
        "vers dix-huit heures quarante-cinq ce soir" to "vers 18h45 ce soir",
        "il arrive à neuf heures zéro deux" to "il arrive à 9h02",
        "de quatorze à seize heures" to "de 14 à 16h",
        "à trois heures deux personnes sont venues" to "à 3h 2 personnes sont venues",
    )

    @Test fun frenchDates() = check(
        "le vingt-trois décembre" to "le 23 décembre",
        "le premier janvier deux mille vingt-sept" to "le 1er janvier 2027",
        "le neuf mai mille neuf cent quatre-vingt-dix-huit" to "le 9 mai 1998",
        "le trente et un août" to "le 31 août",
    )

    @Test fun frenchNumbers() = check(
        "On sera vingt-quatre personnes" to "On sera 24 personnes",
        "soixante et onze" to "71",
        "quatre-vingts pages et quatre-vingt-onze photos" to "80 pages et 91 photos",
        "soixante-dix-sept" to "77",
        "deux cent cinquante mètres" to "250 mètres",
        "deux mille trois cents" to "2300",
        "trois cent mille habitants" to "300\u202F000 habitants",
        "trois millions d'habitants" to "3 millions d'habitants",
        "trois millions cinq cent mille" to "3\u202F500\u202F000",
        "vingt pour cent de remise" to "20 % de remise",
        "cent pour cent d'accord" to "100 % d'accord",
        "trois virgule cinq kilos" to "3,5 kilos",
        "deux virgule zéro cinq" to "2,05",
        "Ça coûte vingt-trois euros cinquante" to "Ça coûte 23,50 €",
        "un euro" to "1 €",
        "cent personnes et mille euros" to "100 personnes et 1000 €",
        "mille deux cent trente-quatre euros et cinquante centimes" to "1234,50 €",
        "vingt euros et trente personnes" to "20 € et 30 personnes",
        "la version deux point zéro" to "la version 2.0",
        "le numéro un et le numéro deux" to "le numéro 1 et le numéro 2",
        "Le billet coûte 23,50 euros." to "Le billet coûte 23,50 €.",
        "dans deux jours et neuf mois" to "dans 2 jours et 9 mois",
        "Trois personnes sont venues. Quinze sont parties." to "3 personnes sont venues. 15 sont parties.",
        "zéro six douze trente-quatre cinquante-six soixante-dix-huit" to "06 12 34 56 78",
        "tous les deux jours" to "tous les 2 jours",
        "quinze ou vingt personnes" to "15 ou 20 personnes",
        "J'ai pris un pain et trois croissants" to "J'ai pris un pain et 3 croissants",
    )

    @Test fun frenchWordsThatStay() = unchanged(
        "J'ai vu un chat et une souris",
        "deux ou trois personnes",
        "une ou deux fois",
        "dans une heure",
        "On y va tous les deux",
        "un dîner à deux",
        "J'ai acheté un téléphone neuf",
        "Quoi de neuf ?",
        "les deux tiers du temps",
        "Il habite rue des Quatre Vents",
        "Mille mercis pour ton aide",
        "Je te l'ai dit cent fois",
        "l'un ou l'autre",
        "un million de fois",
        "un maillot deux-pièces",
        "deux trois trucs à faire",
        "Il a deux et demi",
        "On se voit à midi",
        "Il a coupé la pomme en deux.",
    )

    @Test fun englishTimesAndDates() = check(
        "Let's meet at three thirty" to "Let's meet at 3:30",
        "at six thirty tomorrow" to "at 6:30 tomorrow",
        "The train is at nine oh five" to "The train is at 9:05",
        "It starts at seven p.m. tomorrow" to "It starts at 7 p.m. tomorrow",
        "ten fifteen am" to "10:15 am",
        "at half past two" to "at 2:30",
        "at a quarter to six" to "at 5:45",
        "at five o'clock" to "at 5 o'clock",
        "on December twenty-third" to "on December 23rd",
        "the first of March twenty twenty-seven" to "the 1st of March 2027",
        "in nineteen ninety-nine" to "in 1999",
        "on December twenty third, twenty twenty six" to "on December 23rd, 2026",
    )

    @Test fun englishNumbers() = check(
        "We need twenty-five chairs" to "We need 25 chairs",
        "two hundred and fifty people" to "250 people",
        "a hundred and two" to "102",
        "fifteen thousand people" to "15,000 people",
        "three million people" to "3 million people",
        "ten percent" to "10%",
        "one hundred percent" to "100%",
        "three point five miles" to "3.5 miles",
        "It costs twenty dollars and fifty cents" to "It costs $20.50",
        "every two weeks" to "every 2 weeks",
        "in the two weeks before" to "in the 2 weeks before",
        "the code is four five one nine two" to "the code is 45192",
        "She has six cats" to "She has 6 cats",
    )

    @Test fun englishWordsThatStay() = unchanged(
        "one of them",
        "This one is better",
        "one or two people",
        "the two of us",
        "a hundred people",
        "a second chance",
        "the first time",
        "I may come first",
        "two thirds of the time",
        "I don't have a cent left on me",
        "for a while and to be honest",
        "Give me a second",
    )

    @Test fun keepsPunctuationAndSecondPassesChangeNothing() {
        val once = SpokenNumbers.toDigits("Oui, à quinze heures trente, avec vingt euros… et trois amis !")
        assertEquals("Oui, à 15h30, avec 20 €… et 3 amis !", once)
        assertEquals(once, SpokenNumbers.toDigits(once))
        assertEquals("", SpokenNumbers.toDigits(""))
    }
}
