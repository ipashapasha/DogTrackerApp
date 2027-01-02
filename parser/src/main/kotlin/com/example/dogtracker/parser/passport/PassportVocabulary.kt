package com.example.dogtracker.parser.passport

import com.example.dogtracker.parser.ProcedureKind

/**
 * Word lists for reading a passport. OCR reads Latin script only, so labels are matched by their
 * English half ("Кличка / Name") and products by their Latin trade names, as printed on stickers.
 */
internal object PassportVocabulary {

    /** A product on a vaccine or treatment sticker; [stem] is matched at the start of a word, lower case. */
    class Product(val stem: String, val display: String, val kind: ProcedureKind, val alsoOtherKind: Boolean = false)

    private fun vaccine(stem: String, display: String) = Product(stem, display, ProcedureKind.VACCINE)
    private fun dewormer(stem: String, display: String) = Product(stem, display, ProcedureKind.DEWORM)
    private fun fleaTick(stem: String, display: String) = Product(stem, display, ProcedureKind.FLEA_TICK)

    /** Treats both parasites: the passport section decides which it was recorded as. */
    private fun combined(stem: String, display: String) = Product(stem, display, ProcedureKind.FLEA_TICK, alsoOtherKind = true)

    val products = listOf(
        vaccine("nobivac", "Nobivac"), vaccine("eurican", "Eurican"), vaccine("biocan", "Biocan"),
        vaccine("rabisin", "Rabisin"), vaccine("rabigen", "Rabigen"), vaccine("vanguard", "Vanguard"),
        vaccine("versican", "Versican"), vaccine("canigen", "Canigen"), vaccine("duramune", "Duramune"),
        vaccine("recombitek", "Recombitek"), vaccine("primodog", "Primodog"), vaccine("hexadog", "Hexadog"),
        vaccine("dipentavac", "Dipentavac"), vaccine("multican", "Multican"), vaccine("defensor", "Defensor"),
        vaccine("purevax", "Purevax"), vaccine("felocell", "Felocell"), vaccine("quadricat", "Quadricat"),
        dewormer("milbemax", "Milbemax"), dewormer("drontal", "Drontal"), dewormer("prazicide", "Prazicide"),
        dewormer("caniquantel", "Caniquantel"), dewormer("kanikvantel", "Kanikvantel"), dewormer("procox", "Procox"),
        dewormer("profender", "Profender"), dewormer("milprazon", "Milprazon"), dewormer("prazitel", "Prazitel"),
        dewormer("helmintal", "Helmintal"), dewormer("febtal", "Febtal"), dewormer("polivercan", "Polivercan"),
        dewormer("endogard", "Endogard"), dewormer("cestal", "Cestal"), dewormer("dirofen", "Dirofen"),
        fleaTick("bravecto", "Bravecto"), fleaTick("simparica", "Simparica"), fleaTick("frontline", "Frontline"),
        fleaTick("advantix", "Advantix"), fleaTick("credelio", "Credelio"), fleaTick("seresto", "Seresto"),
        fleaTick("foresto", "Foresto"),
        combined("nexgard", "NexGard"), combined("advocate", "Advocate"), combined("stronghold", "Stronghold"),
        combined("inspector", "Inspector"), combined("broadline", "Broadline"), combined("revolution", "Revolution"),
    )

    /** Words after a product name that belong to it: "Nobivac Rabies", "Eurican DHPPi2-L". */
    val productVariants = setOf(
        "rabies", "rab", "rl", "l4", "lepto", "dhppi", "dhpp", "dhp", "pi", "kc", "puppy", "dp", "tricat", "trio",
        "plus", "spectra", "combo", "forte", "multi", "xl", "l", "m", "s",
    )

    /** A label and the English words that find it; [excluding] rules out look-alikes ("Name of vaccine"). */
    class Label(val words: List<String>, val excluding: Set<String> = emptySet())

    val name = Label(listOf("name"), excluding = setOf("vaccine", "product", "owner", "veterinarian", "pedigree", "of"))
    val breed = Label(listOf("breed"))
    val birthDate = Label(listOf("birth"))
    val chip = Label(listOf("microchip", "number"), excluding = setOf("date", "location", "microchiping", "microchipping"))
    val tattoo = Label(listOf("tattoo"))

    /** Other fields of the profile pages: where a label's value stops. */
    val otherLabels = listOf(
        Label(listOf("species")), Label(listOf("sex")), Label(listOf("color")), Label(listOf("colour")),
        Label(listOf("description")), Label(listOf("identification")), Label(listOf("distinguishing")),
        Label(listOf("pedigree")), Label(listOf("location")), Label(listOf("owner")), Label(listOf("address")),
        Label(listOf("microchiping")), Label(listOf("microchipping")), Label(listOf("coat")),
    )

    /** Filler words left in a label's line after its English words. */
    val labelFillers = setOf("tag", "number", "no", "of", "date", "the")

    /** Section headings: products below one are recorded as its kind. */
    val sections = listOf(
        listOf("rabies") to ProcedureKind.VACCINE,
        listOf("vaccination") to ProcedureKind.VACCINE,
        listOf("vaccinations") to ProcedureKind.VACCINE,
        listOf("deworming") to ProcedureKind.DEWORM,
        listOf("anthelmintic") to ProcedureKind.DEWORM,
        listOf("echinococcus") to ProcedureKind.DEWORM,
        listOf("helminths") to ProcedureKind.DEWORM,
        listOf("ectoparasites") to ProcedureKind.FLEA_TICK,
        listOf("ectoparasite") to ProcedureKind.FLEA_TICK,
        listOf("ticks") to ProcedureKind.FLEA_TICK,
        listOf("fleas") to ProcedureKind.FLEA_TICK,
    )

    /** Column headings of the treatment tables ("Дата / Date", "Вакцина / Name of vaccine"). */
    val columnHeadings = setOf("date", "vaccine", "batch", "veterinarian", "authorised", "authorized", "signature", "manufacturer", "product")

    /** A breed in English (as OCR can read it) with its Russian name. */
    class Breed(val en: String, val ru: String)

    val breeds = listOf(
        Breed("Australian Shepherd", "Австралийская овчарка"),
        Breed("Labrador Retriever", "Лабрадор-ретривер"),
        Breed("Golden Retriever", "Золотистый ретривер"),
        Breed("German Shepherd", "Немецкая овчарка"),
        Breed("Border Collie", "Бордер-колли"),
        Breed("Siberian Husky", "Сибирский хаски"),
        Breed("Alaskan Malamute", "Аляскинский маламут"),
        Breed("Samoyed", "Самоедская собака"),
        Breed("Beagle", "Бигль"),
        Breed("Dachshund", "Такса"),
        Breed("French Bulldog", "Французский бульдог"),
        Breed("English Bulldog", "Английский бульдог"),
        Breed("Pug", "Мопс"),
        Breed("Chihuahua", "Чихуахуа"),
        Breed("Yorkshire Terrier", "Йоркширский терьер"),
        Breed("Jack Russell Terrier", "Джек-рассел-терьер"),
        Breed("Miniature Schnauzer", "Миниатюрный шнауцер"),
        Breed("Giant Schnauzer", "Ризеншнауцер"),
        Breed("Standard Schnauzer", "Миттельшнауцер"),
        Breed("Toy Poodle", "Той-пудель"),
        Breed("Poodle", "Пудель"),
        Breed("Pomeranian", "Померанский шпиц"),
        Breed("German Spitz", "Немецкий шпиц"),
        Breed("Shiba Inu", "Сиба-ину"),
        Breed("Akita Inu", "Акита-ину"),
        Breed("Welsh Corgi Pembroke", "Вельш-корги пемброк"),
        Breed("Welsh Corgi Cardigan", "Вельш-корги кардиган"),
        Breed("Shetland Sheepdog", "Шелти"),
        Breed("Rough Collie", "Колли длинношёрстный"),
        Breed("Doberman", "Доберман"),
        Breed("Rottweiler", "Ротвейлер"),
        Breed("Boxer", "Боксёр"),
        Breed("Cane Corso", "Кане-корсо"),
        Breed("Great Dane", "Немецкий дог"),
        Breed("Bernese Mountain Dog", "Бернский зенненхунд"),
        Breed("Central Asian Shepherd Dog", "Среднеазиатская овчарка"),
        Breed("Caucasian Shepherd Dog", "Кавказская овчарка"),
        Breed("Belgian Shepherd Malinois", "Бельгийская овчарка малинуа"),
        Breed("English Cocker Spaniel", "Английский кокер-спаниель"),
        Breed("American Cocker Spaniel", "Американский кокер-спаниель"),
        Breed("Cavalier King Charles Spaniel", "Кавалер-кинг-чарльз-спаниель"),
        Breed("Shih Tzu", "Ши-тцу"),
        Breed("Maltese", "Мальтийская болонка"),
        Breed("Bichon Frise", "Бишон фризе"),
        Breed("Staffordshire Bull Terrier", "Стаффордширский бультерьер"),
        Breed("American Staffordshire Terrier", "Американский стаффордширский терьер"),
        Breed("Bull Terrier", "Бультерьер"),
        Breed("Weimaraner", "Веймаранер"),
        Breed("Dalmatian", "Далматин"),
        Breed("Basset Hound", "Бассет-хаунд"),
        Breed("Whippet", "Уиппет"),
        Breed("Italian Greyhound", "Левретка"),
        Breed("Russian Toy", "Русский той"),
        Breed("Chinese Crested", "Китайская хохлатая"),
        Breed("Papillon", "Папийон"),
        Breed("Mixed breed", "Метис"),
        Breed("British Shorthair", "Британская короткошёрстная"),
        Breed("Scottish Fold", "Шотландская вислоухая"),
        Breed("Maine Coon", "Мейн-кун"),
        Breed("Sphynx", "Сфинкс"),
        Breed("Siamese", "Сиамская"),
    )
}
