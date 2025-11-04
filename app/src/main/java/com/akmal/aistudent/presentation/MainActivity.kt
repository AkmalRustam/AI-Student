package com.akmal.aistudent.presentation

import android.graphics.Color
import android.os.Bundle
import android.os.Environment
import android.util.Log
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.akmal.aistudent.BuildConfig
import com.akmal.aistudent.R
import com.akmal.aistudent.databinding.ActivityMainBinding
import com.google.ai.client.generativeai.GenerativeModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apache.poi.xwpf.usermodel.BreakType
import org.apache.poi.xwpf.usermodel.ParagraphAlignment
import org.apache.poi.xwpf.usermodel.XWPFDocument
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.xml.namespace.QName

class MainActivity : AppCompatActivity() {

    private val binding by lazy(LazyThreadSafetyMode.NONE) {
        ActivityMainBinding.inflate(layoutInflater)
    }
    private val generativeModel by lazy {
        GenerativeModel(
            modelName = "gemini-2.0-flash",
            apiKey = BuildConfig.GEMINI_API_KEY
        )
    }
    private val processBuilder: StringBuilder = StringBuilder()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(binding.root)
        with(binding) {
            setValues()
            setViews()
            setListeners()
            setObservables()
        }
    }

    private fun ActivityMainBinding.setValues() {

    }

    private fun ActivityMainBinding.setViews() {

    }

    private fun ActivityMainBinding.setListeners() {
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
        btnGenerate.setOnClickListener {
            val subject = etSubject.text.toString().trim()
            val topic = etTopic.text.toString().trim()
            val mainTopicCounts = etTopicCount.text.toString().trim()
            val sheetsCounts = etPageCount.text.toString().trim()
            if (fieldsNotBlank(subject, topic, mainTopicCounts, sheetsCounts)) {
                lifecycleScope.launch {
                    generateDocument(
                        subject = subject,
                        topic = topic,
                        mainTopicCounts = mainTopicCounts.toInt(),
                        sheetsCounts = sheetsCounts.toInt(),
                        docType = MUSTAQIL_ISH
                    )
                }
            } else {
                this@MainActivity.toastMessage("Fields must not be blank!")
            }
        }
    }

    private fun fieldsNotBlank(
        subject: String,
        topic: String,
        mainTopicsCounts: String,
        sheetsCounts: String
    ): Boolean =
        subject.isNotBlank() && topic.isNotBlank() && mainTopicsCounts.isNotBlank() && sheetsCounts.isNotBlank()

    private fun ActivityMainBinding.setObservables() {

    }

    private suspend fun ActivityMainBinding.generateDocument(
        subject: String,
        topic: String,
        mainTopicCounts: Int,
        sheetsCounts: Int,
        docType: String
    ) {
        loadingUIState()
        val minRequiredPages =
            3 + mainTopicCounts // Reja, Kirish, Xulosa, Adabiyotlar + har bir reja uchun kamida 1 varaq
        if (sheetsCounts < minRequiredPages) {
            Log.e(TAG, "Varaqlar soni kam. Kerakli minimal varaqlar soni: $minRequiredPages")
            updateProcessText("Varaqlar soni kam. Kerakli minimal varaqlar soni: $minRequiredPages")
            defaultUIState()
            return
        }
        if (mainTopicCounts <= 0) {
            Log.e(TAG, "Asosiy reja bandlari soni 0 dan katta bo'lishi kerak")
            updateProcessText("Asosiy reja bandlari soni 0 dan katta bo'lishi kerak")
            return
        }
        val staticPages = 3 // Kirish, Xulosa, Adabiyotlar
        val mainContentPages = sheetsCounts - staticPages - 1 // -1 reja varag'i uchun
        // Har bir asosiy bo'lim uchun kerakli SO'ZLAR sonini hisoblash
        val wordsPerMainTopic =
            (mainContentPages.toDouble() / mainTopicCounts * WORDS_PER_PAGE).toInt()
        processBuilder.clear()
        updateProcessText(processBuilder.toString())

        withContext(Dispatchers.IO) {
            try {
                // 1. Reja generatsiya qilish
                val planPrompt =
                    getString(R.string.plan_prompt, subject, topic, docType, mainTopicCounts)
                val planResponse = generateContentWithRetry(planPrompt)
                val mainPlanItems = planResponse.lines().filter { it.isNotBlank() }
                processBuilder.appendLine(getString(R.string.rejalar_generatsiya_qilindi))
                updateProcessText(processBuilder.toString())

                // 2. Kirish qismi
                val introPrompt =
                    getString(R.string.intro_prompt, subject, topic, docType, WORDS_PER_PAGE)
                val introContent = generateContentWithRetry(introPrompt).formatWithoutSymbols()
                processBuilder.appendLine(getString(R.string.kirish_qismi_generatsiya_qilindi))
                updateProcessText(processBuilder.toString())

                // 3. Asosiy qism
                val mainContentParts = mutableListOf<String>()
                mainPlanItems.forEachIndexed { index, planItem ->
                    val mainPartPrompt =
                        getString(R.string.main_part_prompt, topic, planItem, wordsPerMainTopic)
                    val partContent = generateContentWithRetry(mainPartPrompt).formatWithoutSymbols()

                    mainContentParts.add(partContent)
                    processBuilder.appendLine(
                        getString(
                            R.string.reja_uchun_ma_lumot_generatsiya_qilindi,
                            index + 1
                        )
                    )
                    updateProcessText(processBuilder.toString())
                }

                // 4. Xulosa
                val conclusionPrompt =
                    getString(R.string.conclusion_prompt, topic, docType, WORDS_PER_PAGE)
                val conclusionContent = generateContentWithRetry(conclusionPrompt).formatWithoutSymbols()
                processBuilder.appendLine(getString(R.string.xulosa_qismi_generatsiya_qilindi))
                updateProcessText(processBuilder.toString())

                // 5. Foydalanilgan adabiyotlar
                val literaturePrompt = getString(R.string.literature_prompt, topic)
                val literatureContent = generateContentWithRetry(literaturePrompt).formatWithoutSymbols()
                processBuilder.appendLine(getString(R.string.adabiyotlar_ro_yxati_generatsiya_qilindi))
                updateProcessText(processBuilder.toString())

                // 6. Word faylini yaratish
                // Avvalgi javobdagi yangilangan createWordDocument funksiyasi chaqiriladi
                createWordDocument(
                    totalPages = sheetsCounts,
                    topic = topic,
                    mainPlanItems = mainPlanItems,
                    introContent = introContent,
                    mainContentParts = mainContentParts,
                    conclusionContent = conclusionContent,
                    literatureContent = literatureContent,
                    wordsPerMainTopic = wordsPerMainTopic // Varaq to'ldirish uchun bu parametr kerak
                )
            } catch (e: Exception) {
                Log.e(TAG, "Xatolik yuz berdi: ${e.message}", e)
                // Foydalanuvchiga tushunarli xabar ko'rsatish
                val errorMessage = if (e.message?.contains("maximum token") == true) {
                    "Generatsiya hajmi limitdan oshib ketdi."
                } else if (e.message?.contains("429") == true) {
                    "Serverga so'rovlar ko'payib ketdi. Iltimos, birozdan so'ng urinib ko'ring."
                } else {
                    "Noma'lum xatolik: ${e.message}"
                }
                updateProcessText("Xatolik yuz berdi: $errorMessage")
                defaultUIState()
            } finally {
                // finally bloki defaultUIState() ni qaytarishi kerak, lekin xato bo'lmasa,
                // hujjat yaratildi xabari o'chib qolmasligi uchun uni createWordDocument oxiriga ko'chirish mumkin.
                // Hozircha joyida qoldiramiz.
                if (!isFinishing) { // Activity yopilmagan bo'lsa
                    defaultUIState()
                }
            }
            /**
             *
             *         withContext(Dispatchers.IO) {
             *             try {
             *                 // 1. Reja generatsiya qilish
             *                 val planPrompt =
             *                     getString(R.string.plan_prompt, subject, topic, docType, mainTopicCounts)
             *                 val planResponse =
             *                     (generativeModel.generateContent(planPrompt).text ?: EMPTY_STRING)
             *                 val mainPlanItems = planResponse.lines().filter { it.isNotBlank() }
             *                 delay(10000)
             *                 processBuilder.appendLine(getString(R.string.rejalar_generatsiya_qilindi))
             *                 updateProcessText(processBuilder.toString())
             *
             *                 // 2. Kirish qismi
             *                 val introPrompt =
             *                     getString(R.string.intro_prompt, subject, topic, docType, WORDS_PER_PAGE)
             *                 val introContent = (generativeModel.generateContent(introPrompt).text
             *                     ?: EMPTY_STRING).formatWithoutSymbols()
             *                 delay(10000)
             *                 processBuilder.appendLine(getString(R.string.kirish_qismi_generatsiya_qilindi))
             *                 updateProcessText(processBuilder.toString())
             *
             *                 // 3. Asosiy qism
             *                 val mainContentParts = mutableListOf<String>()
             *                 mainPlanItems.forEachIndexed { index, planItem ->
             *                     val mainPartPrompt =
             *                         getString(R.string.main_part_prompt, topic, planItem, wordsPerMainTopic)
             *                     val partContent = (generativeModel.generateContent(mainPartPrompt).text
             *                         ?: EMPTY_STRING).formatWithoutSymbols()
             *                     delay(10000)
             *                     mainContentParts.add(partContent)
             *                     processBuilder.appendLine(
             *                         getString(
             *                             R.string.reja_uchun_ma_lumot_generatsiya_qilindi,
             *                             index + 1
             *                         )
             *                     )
             *                     updateProcessText(processBuilder.toString())
             *                 }
             *
             *                 // 4. Xulosa
             *                 val conclusionPrompt =
             *                     getString(R.string.conclusion_prompt, topic, docType, WORDS_PER_PAGE)
             *                 val conclusionContent = (generativeModel.generateContent(conclusionPrompt).text
             *                     ?: EMPTY_STRING).formatWithoutSymbols()
             *                 delay(10000)
             *                 processBuilder.appendLine(getString(R.string.xulosa_qismi_generatsiya_qilindi))
             *                 updateProcessText(processBuilder.toString())
             *
             *                 // 5. Foydalanilgan adabiyotlar
             *                 val literaturePrompt = getString(R.string.literature_prompt, topic)
             *                 val literatureContent = (generativeModel.generateContent(literaturePrompt).text
             *                     ?: EMPTY_STRING).formatWithoutSymbols()
             *                 processBuilder.appendLine(getString(R.string.adabiyotlar_ro_yxati_generatsiya_qilindi))
             *                 updateProcessText(processBuilder.toString())
             *
             *                 // 6. Word faylini yaratish
             *                 createWordDocument(
             *                     totalPages = sheetsCounts,
             *                     topic = topic,
             *                     mainPlanItems = mainPlanItems,
             *                     introContent = introContent,
             *                     mainContentParts = mainContentParts,
             *                     conclusionContent = conclusionContent,
             *                     literatureContent = literatureContent
             *                 )
             *             } catch (e: Exception) {
             *                 Log.e(TAG, "Xatolik yuz berdi: ${e.message}", e)
             *                 updateProcessText("Xatolik yuz berdi: ${e.message}")
             *                 defaultUIState()
             *             } finally {
             *                 defaultUIState()
             *             }
             *         }
             */
        }
    }

    private suspend fun ActivityMainBinding.loadingUIState() {
        withContext(Dispatchers.Main) {
            progressBar.visibility = View.VISIBLE
            btnGenerate.apply {
                isEnabled = false
                isClickable = false
                isFocusable = false
                setTextColor(
                    Color.TRANSPARENT
                )
            }
        }
    }

    private suspend fun ActivityMainBinding.defaultUIState() {
        withContext(Dispatchers.Main) {
            progressBar.visibility = View.INVISIBLE
            btnGenerate.apply {
                isEnabled = true
                isClickable = true
                isFocusable = true
                setTextColor(
                    getColor(R.color.white)
                )
            }
        }
    }

    private suspend fun generateContentWithRetry(
        prompt: String,
        initialDelay: Long = 4000, // Boshlang'ich kutish vaqti (4 soniya)
        maxDelay: Long = 10000,    // Maksimal kutish vaqti (10 soniya)
        factor: Double = 1.5       // Kutish vaqtini oshirish koeffitsienti
    ): String {
        var currentDelay = initialDelay
        // 1. Cheksiz urinish uchun 'while(true)' siklini ishlatamiz
        while (true) {
            // lifecycleScope korutina kontekstida ekanligini tekshiramiz.
            // Agar generatsiya bekor qilinsa (masalan, foydalanuvchi "Stop" tugmasini bossa),
            // sikl to'xtaydi va CancellationException tashlanadi.
            lifecycleScope.ensureActive()

            try {
                // So'rovni yuborishga harakat qilamiz
                return generativeModel.generateContent(prompt).text ?: EMPTY_STRING
            } catch (e: Exception) {
                // Agar 429 xatoligi bo'lsa...
                if (e.message?.contains("429") == true) {
                    Log.w(TAG, "429 Xatoligi! ${currentDelay / 1000} soniyadan keyin qayta urinish...")
                    updateProcessText("Server band. Qayta urinilmoqda...")
                    delay(currentDelay)

                    // 2. Keyingi kutish vaqtini hisoblaymiz va 10 soniyadan oshirmaymiz
                    currentDelay = (currentDelay * factor).toLong().coerceAtMost(maxDelay)

                } else {
                    // Boshqa turdagi xatolik bo'lsa, uni yuqoriga uzatamiz va siklni to'xtatamiz
                    throw e
                }
            }
        }
    }

    private suspend fun createWordDocument(
        totalPages: Int,
        topic: String,
        mainPlanItems: List<String>,
        introContent: String,
        mainContentParts: List<String>,
        conclusionContent: String,
        literatureContent: String,
        wordsPerMainTopic: Int // 3. Varaq to'ldirish uchun kerak
    ) {
        try {
            val doc = XWPFDocument()

            // 1. REJA VARAG'I (Formatlash o'zgarmagan)
            addStyledParagraph(
                doc,
                getString(R.string.doc_header_plan),
                isBold = true,
                isCentered = true
            )
            addStyledParagraph(doc, "1. ${getString(R.string.doc_header_intro)}")
            mainPlanItems.forEachIndexed { index, item ->
                val cleanItem = item.substringAfter(". ").trim()
                addStyledParagraph(doc, "${index + 2}. $cleanItem")
            }
            addStyledParagraph(
                doc,
                "${mainPlanItems.size + 2}. ${getString(R.string.doc_header_conclusion)}"
            )
            addStyledParagraph(
                doc,
                "${mainPlanItems.size + 3}. ${getString(R.string.doc_header_literature)}"
            )
            doc.createParagraph().createRun().addBreak(BreakType.PAGE)

            // 2. KIRISH VARAG'I (1, 4, 5-talablar qo'llanildi)
            addStyledParagraph(
                doc,
                getString(R.string.doc_header_intro),
                isBold = true,
                isCentered = true
            )
            addStyledParagraph(doc, introContent, isJustified = true, addFirstLineIndent = true)
            doc.createParagraph().createRun().addBreak(BreakType.PAGE)

            // 3. ASOSIY QISM (1, 4, 5-talablar qo'llanildi)
            mainPlanItems.forEachIndexed { index, planItem ->
                val title = planItem.substringAfter(". ").trim()
                val content = mainContentParts.getOrElse(index) { "" } // Xatolikni oldini olish

                addStyledParagraph(
                    doc,
                    title,
                    isBold = true,
                    isCentered = true
                ) // Reja bandi sarlavhasi
                addStyledParagraph(
                    doc,
                    content,
                    isJustified = true,
                    addFirstLineIndent = true
                ) // Reja bandi matni
                doc.createParagraph().createRun()
                    .addBreak(BreakType.PAGE) // Har bir reja yangi varaqdan
            }

            // 4. XULOSA VARAG'I (1, 2, 4, 5-talablar qo'llanildi)
            // Xulosa har doim yangi varaqdan boshlanadi
            addStyledParagraph(
                doc,
                getString(R.string.doc_header_conclusion),
                isBold = true,
                isCentered = true
            )
            addStyledParagraph(
                doc,
                conclusionContent,
                isJustified = true,
                addFirstLineIndent = true
            )
            doc.createParagraph().createRun().addBreak(BreakType.PAGE)

            // 5. ADABIYOTLAR VARAG'I (1, 2, 4-talablar qo'llanildi)
            // Adabiyotlar ham yangi varaqdan boshlanadi, lekin abzats bo'lmaydi
            addStyledParagraph(
                doc,
                getString(R.string.doc_header_literature),
                isBold = true,
                isCentered = true
            )
            addStyledParagraph(doc, literatureContent, isJustified = true)

            // Hujjatni saqlash...
            val file = File(
                getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS),
                "${topic.replace(" ", "_")}.docx"
            )
            FileOutputStream(file).use { out -> doc.write(out) }

            processBuilder.clear() // Eski matnlarni tozalash
            processBuilder.appendLine(getString(R.string.hujjat_muvaffaqiyatli_yaratildi))
            processBuilder.appendLine("Fayl manzili: ${file.absolutePath}")
            updateProcessText(processBuilder.toString())

        } catch (e: IOException) {
            Log.e(TAG, "Fayl yaratishda xatolik: ${e.message}", e)
            updateProcessText("Fayl yaratishda xatolik: ${e.message}")
        }
    }


    /**
     *
     *     private suspend fun createWordDocument(
     *         totalPages: Int,
     *         topic: String,
     *         mainPlanItems: List<String>,
     *         introContent: String,
     *         mainContentParts: List<String>,
     *         conclusionContent: String,
     *         literatureContent: String
     *     ) {
     *         try {
     *             val doc = XWPFDocument()
     *
     *             // 1. Reja varag'i (har doim bir varaq)
     *             addStyledParagraph(
     *                 doc,
     *                 getString(R.string.doc_header_plan),
     *                 isBold = true,
     *                 isCentered = true
     *             )
     *             addStyledParagraph(doc, "1. ${getString(R.string.doc_header_intro)}")
     *             mainPlanItems.forEachIndexed { index, item ->
     *                 // Rejadagi "1. ", "2. " kabi raqamlarni olib tashlab, to'g'ri formatlash
     *                 val cleanItem = item.substringAfter(". ").trim()
     *                 addStyledParagraph(doc, "${index + 2}. $cleanItem")
     *             }
     *             addStyledParagraph(
     *                 doc,
     *                 "${mainPlanItems.size + 2}. ${getString(R.string.doc_header_conclusion)}"
     *             )
     *             addStyledParagraph(
     *                 doc,
     *                 "${mainPlanItems.size + 3}. ${getString(R.string.doc_header_literature)}"
     *             )
     *             doc.createParagraph().createRun().addBreak(BreakType.PAGE)
     *
     *             // 2. Kirish qismi
     *             addStyledParagraph(
     *                 doc,
     *                 getString(R.string.doc_header_intro),
     *                 isBold = true,
     *                 isCentered = true
     *             )
     *             addStyledParagraph(doc, introContent, isJustified = true)
     *             doc.createParagraph().createRun().addBreak(BreakType.PAGE)
     *
     *             // Asosiy qism va qolgan bo'limlar uchun umumiy mantiq
     *             val allContent = mutableListOf<Pair<String, String>>()
     *             mainPlanItems.forEachIndexed { index, planItem ->
     *                 allContent.add(
     *                     planItem.substringAfter(". ").trim() to mainContentParts[index],
     *                 )
     *             }
     *             allContent.add(getString(R.string.doc_header_conclusion) to conclusionContent)
     *             allContent.add(getString(R.string.doc_header_literature) to literatureContent)
     *
     *             // Qolgan varaqlarni hisoblash
     *             var remainingPages = totalPages - 2.0 // Reja va Kirish uchun 2 varaq ayirildi
     *
     *             allContent.forEachIndexed { index, (title, content) ->
     *                 val isLastPart = index == allContent.lastIndex
     *
     *                 addStyledParagraph(doc, title, isBold = true, isCentered = true)
     *                 addStyledParagraph(doc, content)
     *
     *                 if (!isLastPart) {
     *                     val nextTitle = allContent[index + 1].first
     *                     val nextContent = allContent[index + 1].second
     *                     val currentContentWords = content.split(" ").size
     *                     val nextContentWords = nextContent.split(" ").size
     *
     *                     // Joriy bo'lim va keyingi bo'lim bir varaqqa sig'adimi?
     *                     val combinedPages =
     *                         (currentContentWords / WORDS_PER_PAGE) + (nextContentWords / WORDS_PER_PAGE)
     *
     *                     // Agar joriy bo'limdan keyin yangi varaqqa o'tish kerak bo'lsa (yoki sahifa to'lsa)
     *                     if (remainingPages > 1 && combinedPages > 1) {
     *                         doc.createParagraph().createRun().addBreak(BreakType.PAGE)
     *                         remainingPages--
     *                     } else {
     *                         // Agar sig'sa, bo'sh joy tashlaymiz, lekin yangi sahifaga o'tmaymiz
     *                         doc.createParagraph()
     *                     }
     *                 }
     *             }
     *
     *             // Hujjatni saqlash
     *             try {
     *                 val file = File(
     *                     getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS),
     *                     "${topic.replace(" ", "_")}.docx"
     *                 )
     *                 FileOutputStream(file).use { out ->
     *                     doc.write(out)
     *                 }
     *                 Log.d(TAG, "Word fayl muvaffaqiyatli saqlandi: ${file.absolutePath}")
     *             } catch (e: Exception) {
     *                 Log.e(TAG, "Faylni saqlashda xatolik: ${e.message}", e)
     *             }
     *
     *             processBuilder.appendLine(getString(R.string.hujjat_muvaffaqiyatli_yaratildi))
     *             updateProcessText(processBuilder.toString())
     *
     *         } catch (e: IOException) {
     *             Log.e(TAG, "Fayl yaratishda xatolik: ${e.message}", e)
     *             updateProcessText("Fayl yaratishda xatolik: ${e.message}")
     *         }
     *     }
     */

    private fun addStyledParagraph(
        doc: XWPFDocument,
        text: String,
        isBold: Boolean = false,
        isCentered: Boolean = false,
        isJustified: Boolean = false,
        addFirstLineIndent: Boolean = false,
        lineSpacing: Double = 1.5
    ) {
        val paragraph = doc.createParagraph()

        // Tekislashni o'rnatish
        if (isCentered) {
            paragraph.alignment = ParagraphAlignment.CENTER
        } else if (isJustified) {
            paragraph.alignment = ParagraphAlignment.BOTH
        }

        if (addFirstLineIndent) {
            paragraph.firstLineIndent = 567 // 1 sm ga yaqin (1440 twips = 1 inch)
        }

        paragraph.spacingBetween = lineSpacing

        // Matn stilini o'rnatish
        val run = paragraph.createRun()
        run.isBold = isBold

        // Matnni xatboshilarga bo'lib yozish (agar mavjud bo'lsa)
        text.lines().forEachIndexed { index, line ->
            if (index == 0) {
                run.setText(line)
            } else {
                run.addBreak() // Yangi qator (Enter)
                run.setText(line)
            }
        }

        run.fontFamily = "Times New Roman"
        run.fontSize = 14
    }

    private fun getPages(document: XWPFDocument): Int {
        return document.properties.extendedProperties.pages
    }

    fun removePage(doc: XWPFDocument, pageNumber: Int): Boolean {
        if (pageNumber < 1 || pageNumber > doc.properties.extendedProperties.pages) {
            Log.e(TAG, "Noto'g'ri sahifa raqami: $pageNumber. Hujjatda ${doc.properties.extendedProperties.pages} sahifa bor.")
            return false
        }

        // O'chiriladigan elementlar ro'yxati
        val elementsToRemove = mutableListOf<Int>()
        var currentPage = 1

        doc.paragraphs.forEachIndexed { index, paragraph ->
            // Har bir paragrafda "lastRenderedPageBreak" borligini tekshiramiz.
            // Bu POI tomonidan qo'yiladigan maxsus belgi.
            val runs = paragraph.ctp.rList
            for (run in runs) {
                val fldChars = run.selectChildren(
                    QName(
                        "http://schemas.openxmlformats.org/wordprocessingml/2006/main",
                        "lastRenderedPageBreak"
                    )
                )
                if (fldChars.isNotEmpty()) {
                    currentPage++
                }
            }

            // Agar joriy paragraf o'chiriladigan sahifada bo'lsa, uning indeksini ro'yxatga qo'shamiz
            if (currentPage == pageNumber) {
                elementsToRemove.add(index)
            } else if (currentPage > pageNumber) {
                // Kerakli sahifadan o'tib ketgan bo'lsak, siklni to'xtatamiz
                return@forEachIndexed
            }
        }

        if (elementsToRemove.isEmpty()) {
            Log.w(TAG, "$pageNumber-sahifada o'chirish uchun elementlar topilmadi.")
            return false
        }

        // Topilgan elementlarni teskari tartibda o'chiramiz (indekslar o'zgarib ketmasligi uchun)
        elementsToRemove.reversed().forEach { index ->
            doc.removeBodyElement(index)
        }

        Log.d(TAG, "$pageNumber-sahifa muvaffaqiyatli olib tashlandi.")
        return true
    }

    private suspend fun updateProcessText(text: String) {
        withContext(Dispatchers.Main) {
            binding.tvProcess.text = text
        }
    }

    companion object {
        private const val TAG = "MainActivityTag"
        private const val MUSTAQIL_ISH = "Mustaqil ish"

        private const val REFERAT = "Referat"
        private const val EMPTY_STRING = ""
        private const val WORDS_PER_PAGE = 280
        private const val DELAY_TIME_MILLIS = 10_000L
    }
}