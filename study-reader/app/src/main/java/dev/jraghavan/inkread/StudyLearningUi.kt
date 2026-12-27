/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import java.time.ZoneId
import java.util.UUID
import org.vaachak.study.core.vault.*

/** Learning views are deliberately separate from ReaderActivity and the firmware ink thread. */
internal class StudyLearningUi(private val ui: StudyHomeActivity) {
    private val data get() = ui.data
    private val now get() = ui.now
    private val store get() = ui.store
    private val timer = Handler(Looper.getMainLooper())
    private var selectedDeck: UUID? = null
    private var index = 0
    private var cards: List<TutorRef>? = null
    private var revealed = false
    private var practiceNext = false
    private var preview: TutorPlanPreview? = null
    private var planSelection: List<TutorPlanTask> = emptyList()
    private var history = false
    private fun label(text:String, size:Float=20f, strong:Boolean=false) { ui.label(text,size,strong) }
    private fun action(text:String, onClick:()->Unit) = ui.action(text,onClick=onClick)
    private fun <T> change(block:()->T) = ui.work(block) { ui.refresh() }
    private fun learning(block:LearningLedger.()->Unit) = change { store.learning(block) }
    private fun tutor(block:TutorLedger.()->Unit) = change { store.tutor(block) }
    internal fun moment():ExamMoment {
        val boot=try{Settings.Global.getInt(ui.contentResolver,Settings.Global.BOOT_COUNT,-1)}catch(_:SecurityException){-1}
        return ExamMoment(now,SystemClock.elapsedRealtime(),boot)
    }
    fun pause() { timer.removeCallbacksAndMessages(null) }
    fun sync() = Unit
    fun resetFocus() { cards=null;practiceNext=false;revealed=false;preview=null;planSelection=emptyList();history=false;index=0;pause() }
    fun back():Boolean {
        if(data.activeExam()!=null || activeTutor(data)!=null || data.pendingPractice().isNotEmpty()){saveAndLeave();return true}
        if(cards!=null){ui.confirm("Leave this review?"){resetFocus();ui.redraw()};return true}
        return false
    }
    fun renderFocus():Boolean {
        pause()
        val active=data.activeExam()
        if(active!=null){examScreen(ExamView(active,data.examItems(active.id).map{it.content as ExamItem}));return true}
        val tutor=activeTutor(data)
        if(tutor!=null){
            when(val view=TutorLedger(data.entries).workspace()){
                is TutorWorkspace.Lesson -> lessonScreen(view.view)
                is TutorWorkspace.Diagnostic -> diagnosticScreen(view.view)
                else -> error("Invalid active session")
            };return true
        }
        if(cards!=null){reviewScreen();return true}
        if(data.pendingPractice().isNotEmpty()){practiceScreen();return true}
        return false
    }
    private fun saveAndLeave() {
        ui.confirm(if(data.activeExam()!=null) "Leave with saved answers? The exam timer continues. Open Study to resume." else "Leave the saved session? Open Study to resume.") { ui.finish() }
    }
    fun render(page:String){when(page){
        "Flashcards"->flashcards();"Practice"->practiceHub();"Question bank"->questions();"Exams"->exams()
        "Results"->results();"Tutor"->tutorHub();"Curriculum"->curriculum();"Evidence"->evidence()
        "Diagnostic history"->diagnosticHistory();"Planner"->planner()
    }}
    private fun practiceHub() {
        ui.paired({
            ui.panel("Flashcards") { label("${data.due(now).size} due · ${StudyR4Presentation.quantity(data.decks.size, "deck")}",17f);action("Decks and flashcards"){ui.navigate("Flashcards")};action("Review due cards"){beginReview(data.due(now))} }
            ui.panel("Question bank") { label(StudyR4Presentation.quantity(data.questions.size, "authored question"),17f);action("Question bank"){ui.navigate("Question bank")};action("Quick practice"){selectPractice()} }
        },{
            ui.panel("Exams") { label("Timed mock examinations",17f);action("Exam setup and history"){ui.navigate("Exams")} }
            ui.panel("Results") { label("${StudyR4Presentation.quantity(data.attempts.size, "practice attempt")} · ${StudyR4Presentation.quantity(data.examHeaders().size, "exam")}",17f);action("Results and mistakes"){ui.navigate("Results")} }
        })
    }
    private fun tutorHub() {
        label("Offline tutor",24f,true);label("Feedback comes from your authored lessons and answers. No AI or network service.",17f)
        if (ui.excerptDestination == StudyR410Routes.Destination.TUTOR) ui.readerExcerpt?.let { excerpt ->
            ui.panel("Study the selected passage") {
                label(excerpt.text,17f);ui.sourceButton(excerpt.source)
                val linked = data.tutorEntries().filter { (it.content as? TutorTopic)?.source?.edition == excerpt.source.edition }
                if (linked.isEmpty()) label("No authored topic is linked to this edition. Open curriculum to author one.",17f)
                else window(linked) { row -> action("Study: ${(row.content as TutorTopic).title}") { ui.shell("Linked topic",true); topic(row) } }
                action("Discard reader excerpt") { ui.discardReaderExcerpt();ui.redraw() }
            }
        }
        ui.paired({
            ui.panel("Curriculum") { label("Subjects, topics, objectives and prerequisites",17f);action("Open curriculum"){ui.navigate("Curriculum")} }
            ui.panel("Lessons and diagnostics") {
                action("Choose a topic"){ui.navigate("Curriculum")}
                action("Guided lesson"){ui.navigate("Curriculum")}
                action("Problem solving"){selectPractice()}
                action("Revision"){ui.navigate("Flashcards")}
                action("Diagnostic history"){ui.navigate("Diagnostic history")}
            }
        },{
            ui.panel("Learning evidence") { action("Coverage, recall and understanding"){ui.navigate("Evidence")} }
            val topics = data.tutorEntries().filter { it.content is TutorTopic }
                .sortedWith(compareBy<LearningEntry> { (it.content as TutorTopic).sequence }.thenBy { it.id })
            if (topics.isNotEmpty()) {
                ui.panel("Learning path") {
                    label(StudyR4Presentation.quantity(topics.size, "authored topic"),17f)
                    val records = data.tutorEntries()
                    topics.take(3).forEach { row ->
                        val value = row.content as TutorTopic
                        val lesson = records.firstOrNull { (it.content as? TutorLesson)?.topic?.matches(row) == true }
                        val completed = records.any {
                            val run = it.content as? TutorLessonRun
                            lesson != null && run != null && run.state == TutorRunState.COMPLETED && run.frozen.topic.matches(row) && run.lesson.matches(lesson)
                        }
                        val blocked = TutorLedger(data.entries).blockers(row.ref()).isNotEmpty()
                        label("${value.title} · ${StudyR412Presentation.topicStatus(lesson != null, completed, blocked)}",17f)
                        action("Open topic: ${value.title}") { ui.shell("Learning topic",true); topic(row); action("Back to Tutor") { ui.navigate("Tutor") } }
                    }
                    action("Browse learning path") { ui.navigate("Curriculum") }
                }
                ui.panel("Study materials") {
                    label("${StudyR4Presentation.quantity(data.cards.size, "flashcard")} · ${StudyR4Presentation.quantity(data.questions.size, "authored question")}",17f)
                    action("Open source-linked topics") { ui.navigate("Curriculum") }
                }
            }
            ui.panel("Planning and preferences") {
                action("Daily learning plan"){ui.navigate("Planner")}
                action("Learning preferences"){preferences()}
                val saved=data.tutorEntries().singleOrNull{(it.content as? TutorPreferences)?.subject==null && it.content is TutorPreferences}
                if(saved!=null)action("Reset learning preferences"){
                    ui.confirm("Restore default learning preferences? Saved lessons, plans and diagnostic history are kept.") {
                        tutor{remove(saved.ref())}
                    }
                }
            }
        })
    }
    private fun results() {
        action("Exam results"){ui.navigate("Exams")}
        label("Practice history",24f,true)
        val attempts=data.attempts.values.toList().sortedByDescending{(it.first().content as PracticeItem).at}
        if(attempts.isEmpty())label("No completed practice rounds yet.")
        window(attempts){rows->practiceResult(rows.map{it.content as PracticeItem})}
    }
    private fun answers(options:List<String>, selected:Set<Int>) = selected.sorted().joinToString("; "){options[it]}.ifEmpty{"Unanswered"}
    private fun practiceResult(items:List<PracticeItem>) {
        label("${items.count{it.correct}} / ${items.size} correct",24f,true)
        action("Review answers"){
            ui.shell("Practice result",true)
            items.forEach{item->
                label(item.question.prompt,24f,true);label(if(item.correct)"Correct" else "Incorrect")
                label("Your answer: ${answers(item.question.options,item.selected)}")
                label("Correct answer: ${answers(item.question.options,item.question.correct)}")
                label(item.question.explain);ui.sourceButton(item.question.source)
            }
            action("Retry missed questions"){beginPractice(items.filterNot{it.correct}.map{it.questionEntry},false)}
            action("Back to results"){ui.navigate("Results")}
        }
    }
    private fun deckName(row:LearningEntry)=(row.content as LearningDeck).name
    private fun flashcards(){
        label("Due now: ${data.due(now).size}",24f,true)
        action("Review all due cards"){beginReview(data.due(now))}
        action("Create deck"){ui.fields("Create deck",listOf("Deck name" to "")){v->learning{deck(v[0])}}}
        val decks=data.decks
        if(decks.isEmpty()){label("Create a deck, then add or import authored cards.");return}
        val deck=decks.firstOrNull{it.id==selectedDeck}?:decks.first();selectedDeck=deck.id
        action("Deck: ${deckName(deck)}"){ui.choose("Deck",decks.map(::deckName)){selectedDeck=decks[it].id;index=0;ui.redraw()}}
        action("Review due in this deck"){beginReview(data.due(now,deck.id))}
        ui.readerExcerpt?.takeIf { ui.excerptDestination == StudyR410Routes.Destination.FLASHCARD }?.let { excerpt ->
            label("Reader excerpt ready. Choose a deck, then write a question.",17f)
            action("Create flashcard from reader excerpt") {
                ui.fields("Flashcard from reader", listOf("Front (question)" to "", "Back (excerpt)" to excerpt.text)) { values ->
                    ui.work({
                        require(ui.books.any { it.name == excerpt.source.edition.documentId })
                        store.learning { card(deck.id, CardDraft(values[0], values[1], excerpt.source), now) }
                    }) { ui.discardReaderExcerpt(); ui.refresh() }
                }
            }
            action("Discard reader excerpt") { ui.discardReaderExcerpt(); ui.redraw() }
        }
        action("New flashcard"){editCard(deck,null)}
        action("Import cards (JSON)"){ui.importCards(deck.id)}
        action("Rename deck"){ui.fields("Rename deck",listOf("Name" to deckName(deck))){v->learning{deck(v[0],deck)}}}
        action("Delete empty deck"){ui.confirm("Delete this deck if empty?"){learning{delete(deck.id,deck.revision)}}}
        val rows=data.cards.filter{(it.content as LearningCard).deck==deck.id}
        label(StudyR4Presentation.quantity(rows.size, "card"),17f)
        window(rows){row->
            val card=row.content as LearningCard
            label(card.draft.front,24f,true)
            label(if(card.schedule.dueAt<=now)"Due" else "Due ${java.time.Instant.ofEpochMilli(card.schedule.dueAt).atZone(ZoneId.systemDefault()).toLocalDate()}",17f)
            action("Edit card"){editCard(deck,row)};action("Delete card"){ui.confirm("Delete this card? Historical reviews remain."){learning{delete(row.id,row.revision)}}}
            ui.sourceButton(card.draft.source)
        }
    }
    private fun editCard(deck:LearningEntry,row:LearningEntry?){
        val old=row?.content as? LearningCard
        ui.fields("Flashcard",listOf("Front" to (old?.draft?.front?:""),"Back" to (old?.draft?.back?:""))){v->
            val save:(org.vaachak.study.core.ReaderSourceAnchor?)->Unit={source->learning{card(deck.id,CardDraft(v[0],v[1],source),now,row)}}
            if(old!=null)save(old.draft.source) else ui.selectSource(save)
        }
    }
    private fun beginReview(rows:List<LearningEntry>){if(rows.isEmpty()){ui.message("No due cards");return};cards=rows.map{it.ref()};revealed=false;ui.redraw()}
    private fun reviewScreen(){
        ui.shell("Flashcard review",true)
        val refs=cards.orEmpty()
        if(refs.isEmpty()){label("Review complete",28f,true);action("Done"){resetFocus();ui.redraw()};return}
        val row=data.cards.firstOrNull { refs.first().matches(it) }
        if(row==null || (row.content as LearningCard).schedule.dueAt>now) {
            label("A queued card changed or is no longer due. Finish this review and start a fresh one.",24f,true)
            action("Finish review"){resetFocus();ui.redraw()}
            return
        }
        val c=row.content as LearningCard
        ui.panel("Question") {
            label(c.draft.front,28f,true)
            if(!revealed) ui.action("Reveal answer",primary=true){revealed=true;ui.redraw()}
        }
        if(revealed) {
            ui.panel("Answer") { label(c.draft.back,24f) }
            val reviewedAt=now
            ui.panel("Rate your recall") {
                if(reviewedAt>=c.schedule.dueAt) CardRating.entries.forEach{rating->
                    val next=LearningScheduler.next(c.schedule,rating,reviewedAt)
                    val interval=StudyR4Presentation.interval(next.days,next.dueAt-reviewedAt)
                    action("${rating.name.lowercase().replaceFirstChar{it.uppercase()}} · $interval"){
                        ui.work({store.learning{rate(row.id,row.revision,rating,now)}}){cards=refs.drop(1);revealed=false;ui.refresh()}
                    }
                } else label("This card is no longer due. Finish review and reopen it.")
                ui.sourceButton(c.draft.source)
            }
        }
        action("Finish review"){resetFocus();ui.redraw()}
    }
    private fun questions(){
        label(StudyR4Presentation.quantity(data.questions.size, "authored question"),24f,true)
        action("New question"){editQuestion(null)};action("Import questions (JSON)"){ui.importQuestions()}
        action("Practice questions"){selectPractice()}
        action(if(history)"Hide attempt history" else "Practice history"){history=!history;index=0;ui.redraw()}
        if(history){window(data.attempts.values.toList().sortedByDescending{(it.first().content as PracticeItem).at}){rows->
            practiceResult(rows.map{it.content as PracticeItem})
        };return}
        window(data.questions){row->val q=row.content as QuestionDraft;label(q.prompt,24f,true);label(q.topic,17f);action("Edit question"){editQuestion(row)};action("Delete question"){ui.confirm("Delete this question? Frozen historical attempts remain."){learning{delete(row.id,row.revision)}}};ui.sourceButton(q.source)}
    }
    private fun editQuestion(row:LearningEntry?){
        val old=row?.content as? QuestionDraft
        ui.choose("Question type",listOf("Single choice","Multiple choice","True / False")){i->
            val type=QuestionType.entries[i]
            val fields=mutableListOf("Topic" to (old?.topic?:""),"Prompt" to (old?.prompt?:""))
            if(type!=QuestionType.TRUE_FALSE)fields.add("Options (one per line)" to (old?.options?.joinToString("\n")?:""))
            fields.add("Explanation" to (old?.explain?:""))
            ui.fields("Question",fields){v->
                val options=if(type==QuestionType.TRUE_FALSE)listOf("True","False")else v[2].lines().map{it.trim()}.filter{it.isNotEmpty()}
                if(options.size !in 2..6){ui.message("Enter two to six options");return@fields}
                val chosen:(Set<Int>)->Unit={correct->
                    val save:(org.vaachak.study.core.ReaderSourceAnchor?)->Unit={source->learning{question(QuestionDraft(v[0],type,v[1],QuestionChoices(options,correct),v.last(),source),row)}}
                    if(old==null)ui.selectSource(save)else save(old.source)
                }
                if(type==QuestionType.MULTIPLE)ui.chooseMany("Correct answers",options,StudyR49Rules.retainedChoices(old?.options.orEmpty(),old?.correct.orEmpty(),options),chosen) else ui.choose("Correct answer",options){chosen(setOf(it))}
            }
        }
    }
    private fun selectPractice(){
        val topics=data.questions.map{(it.content as QuestionDraft).topic}.distinct().sorted()
        ui.choose("Practice topic",listOf("All topics")+topics){i->
            val rows=data.questions.filter{i==0||(it.content as QuestionDraft).topic==topics[i-1]}
            if(rows.isEmpty()){ui.message("No available questions");return@choose}
            ui.fields("Practice setup",listOf("Questions (1–${rows.size.coerceAtMost(LearningLimits.MAX_BATCH)})" to rows.size.coerceAtMost(20).toString())){values->
                val count=runCatching{StudyR4Presentation.selectedCount(values[0],rows.size,LearningLimits.MAX_BATCH)}.getOrNull()
                if(count==null)ui.message("Enter an available question count")else beginPractice(rows.take(count))
            }
        }
    }
    private fun beginPractice(rows:List<LearningEntry>, independent:Boolean = true) {
        if(rows.isEmpty()){ui.message("No questions available");return}
        ui.work({store.practice{start(rows,independent)}}){practiceNext=true;ui.refresh()}
    }
    private fun select(old:Set<Int>,i:Int,type:QuestionType)=if(type==QuestionType.MULTIPLE) {if(i in old)old-i else old+i} else setOf(i)
    private fun practiceScreen(){
        val rows=data.pendingPractice(); if(rows.isEmpty())return
        val cursor=rows.indexOfFirst{!(it.content as PendingPracticeItem).checked}
        val position=if(cursor<0)rows.lastIndex else if(cursor>0&&!practiceNext)cursor-1 else cursor
        val row=rows[position];val p=row.content as PendingPracticeItem;val q=p.question
        ui.shell("Practice ${position+1} / ${rows.size}",true);label(q.prompt,28f,true)
        q.options.forEachIndexed{i,s->ui.action(s,i in p.selected){if(!p.checked)change{store.practice{select(row.id,row.revision,select(p.selected,i,q.type))}}}}
        if(!p.checked)action("Check answer"){
            if(p.selected.isEmpty())ui.message("Choose an answer")else ui.work({store.practice{check(row.id,row.revision)}}){practiceNext=false;ui.refresh()}
        }else{
            label(if(p.selected==q.correct)"Correct" else "Incorrect",24f,true);label("Answer: ${q.correct.sorted().joinToString("; "){q.options[it]}}");label(q.explain)
            if(cursor<0)action("Save practice result"){ui.work({store.practice{finish(p.attempt,now)}}){practiceNext=false;history=true;ui.refresh()}}
            else action("Next question"){practiceNext=true;ui.redraw()}
        }
        action("Save & leave"){saveAndLeave()}
        action("Discard unfinished round"){ui.confirm("Discard this saved practice round?"){ui.work({store.practice{discard(p.attempt)}}){practiceNext=false;ui.refresh()}}}
    }
    private fun exams(){
        label("Mock examinations",24f,true);label("Questions are frozen when the exam starts. The timer continues when you leave the application.",17f)
        action("Start timed exam"){
            if(data.questions.isEmpty()){ui.message("Add questions first");return@action}
            val topics=data.questions.map{(it.content as QuestionDraft).topic}.distinct().sorted()
            ui.choose("Exam topic",listOf("All topics")+topics){i->
                val topic=topics.getOrNull(i-1);val count=data.questions.count{topic==null||(it.content as QuestionDraft).topic==topic}
                ui.fields("Exam setup",listOf("Questions (1–${count.coerceAtMost(100)})" to count.coerceAtMost(10).toString(),"Minutes (1–180)" to "20")){v->
                    val size=runCatching{StudyR4Presentation.selectedCount(v[0],count,LearningLimits.MAX_BATCH)}.getOrNull()
                    val minutes=v[1].toIntOrNull()
                    if(size==null || minutes==null || minutes !in 1..ExamRules.MAX_MINUTES){ui.message("Invalid exam settings");return@fields}
                    ui.choose("Penalty for incorrect answers",listOf("0 points","0.25 points","0.5 points","1 point")){penalty->
                        val rules=ExamRules(size,minutes,ExamRules.PENALTIES[penalty])
                        ui.confirm("Start ${StudyR4Presentation.quantity(rules.count, "question")} for ${StudyR4Presentation.quantity(rules.minutes, "minute")}? Correct +1, incorrect −${rules.penalty/4.0}, unanswered 0. The timer continues if you leave."){change{store.exam{start(topic,rules,moment())}}}
                    }
                }
            }
        }
        window(data.examHeaders().sortedByDescending{(it.content as ExamHeader).timing.start.wall}){row->
            val header=row.content as ExamHeader;val items=data.examItems(row.id).map{it.content as ExamItem};val score=ExamScore.calculate(items,header.rules)
            label("${score.correct}/${score.total} correct · ${score.quarters/4.0} points",24f,true);label(header.end.name.lowercase(),17f)
            label("${score.correct} correct · ${score.incorrect} incorrect · ${score.unanswered} unanswered",17f)
            action("Review answers"){
                ui.shell("Exam result",true)
                label("${score.correct}/${score.total} correct · ${score.quarters/4.0} points",28f,true)
                items.groupBy{it.question.topic}.forEach{(topic,group)->label("$topic · ${group.count{it.pointsCorrect}}/${group.size} correct",17f)}
                items.forEach{item->
                    label(item.question.prompt,24f,true)
                    label("Your answer: ${answers(item.question.options,item.selected)}")
                    label("Correct answer: ${answers(item.question.options,item.question.correct)}")
                    label(item.question.explain);ui.sourceButton(item.question.source)
                }
                action("Back to exams"){ui.redraw()}
            }
            action("Retry missed questions"){beginPractice(items.filterNot{it.pointsCorrect}.map{it.questionEntry},false)}
        }
    }
    private fun examScreen(view:ExamView){
        ui.shell("Exam ${view.position+1} / ${view.questions.size}",true)
        val clock=moment();val remaining=minOf(view.wallDeadline-clock.wall,view.elapsedDeadline-clock.elapsed).coerceAtLeast(0)
        label("Time remaining: ${(remaining+59999)/60000} min · ${view.questions.count{it.selected.isNotEmpty()}} answered",17f)
        val q=view.questions[view.position]
        fun apply(action:ExamAction){change{store.exam{apply(view.id,view.revision,action,moment())}}}
        ui.paired({
            ui.panel(q.prompt,28f) {
                q.options.forEachIndexed{i,s->ui.action(s,i in q.selected){apply(ExamAction.Select(select(q.selected,i,q.type)))}}
                action("Clear answer"){apply(ExamAction.Select(emptySet()))};action(if(q.flagged)"Remove flag" else "Flag question"){apply(ExamAction.Flag)}
                if(view.position>0)action("Previous question"){apply(ExamAction.Navigate(view.position-1))}
                if(view.position+1<view.questions.size)action("Next question"){apply(ExamAction.Navigate(view.position+1))}
            }
        },{
            val first=view.position/5*5
            ui.panel("Question navigator"){
                (first until minOf(first+5,view.questions.size)).forEach{i->
                    val item=view.questions[i]
                    ui.action("${i+1} · ${StudyR4Presentation.examStatus(item.selected.isNotEmpty(),item.flagged)}",i==view.position){apply(ExamAction.Navigate(i))}
                }
                action("Jump to question"){ui.choose("Question",view.questions.mapIndexed{i,x->"${i+1} · ${StudyR4Presentation.examStatus(x.selected.isNotEmpty(),x.flagged)}"}){apply(ExamAction.Navigate(it))}}
            }
            action("Save & leave"){saveAndLeave()}
            ui.action("Submit exam",primary=true){ui.confirm("Submit ${view.questions.count{it.selected.isNotEmpty()}} answered and ${view.questions.count{it.selected.isEmpty()}} unanswered questions? Answers can no longer change."){apply(ExamAction.Submit)}}
        })
        // No per-second redraw on E Ink; a single deadline event refreshes the persisted clock.
        if (ui.foreground) timer.postDelayed({apply(ExamAction.Refresh)},remaining.coerceAtLeast(1))
    }
    private fun curriculum(){
        label("Offline tutor",24f,true);label("Author lessons, objectives and questions. Feedback uses your authored answers and explanations; no AI.",17f)
        action("Learning preferences"){preferences()}
        action("Diagnostic history"){diagnosticHistory()}
        action("New curriculum"){ui.fields("Curriculum",listOf("Name" to "")){v->tutor{subject(v[0])}}}
        val subjects=data.tutorEntries().filter{it.content is TutorSubject}
        val topics=data.tutorEntries().filter{it.content is TutorTopic}
        subjects.forEach{s->
            label((s.content as TutorSubject).name,24f,true)
            action("Add topic"){createTopic(s)}
            topics.filter{(it.content as TutorTopic).subject==s.id}.sortedBy{(it.content as TutorTopic).sequence}.forEach{row->topic(row)}
        }
    }
    private fun evidence() {
        val rows=TutorLedger(data.entries).evidence(now)
        val topics=data.tutorEntries().filter{it.content is TutorTopic}
        if(rows.isEmpty())label("No topic evidence yet. Add a curriculum and complete authored activities.")
        window(rows){e->
            val title=(topics.firstOrNull{it.id==e.topic.id}?.content as? TutorTopic)?.title?:"Topic"
            ui.panel(title){
                label("Objective coverage: ${e.acknowledged}/${e.objectives}")
                label("Recall: ${e.recall.count{it.rating!=null}} rated · ${e.recall.count{it.due}} due · ${e.recall.size} mapped")
                label("Understanding: ${e.understanding.percentage?.let{"$it%"}?:"Not assessed"}")
                label("${e.understanding.correct}/${StudyR4Presentation.quantity(e.understanding.total, "response")} · ${e.understanding.assessment.name.lowercase().replace('_',' ')}",17f)
                label("${StudyR4Presentation.quantity(e.staleMappings, "stale mapping")} · ${e.understanding.excluded} excluded · ${StudyR4Presentation.quantity(e.understanding.duplicates, "duplicate response")}",17f)
            }
        }
    }
    internal fun preferences(){
        val previous=data.tutorEntries().singleOrNull{(it.content as? TutorPreferences)?.subject==null && it.content is TutorPreferences}
        val old=previous?.content as? TutorPreferences
        ui.fields("Learning preferences",listOf("Goal" to (old?.goal?:"Learn consistently"),"Language" to (old?.language?:"English"),"Minutes per day" to (old?.minutes?:30).toString(),"Goal date (YYYY-MM-DD, optional)" to (old?.goalDate?.toString()?:""))){v->
            val minutes=v[2].toIntOrNull();val date=runCatching{v[3].takeIf{it.isNotBlank()}?.let(java.time.LocalDate::parse)}
            if(minutes==null||minutes !in 5..180||date.isFailure){ui.message("Invalid minutes or goal date");return@fields}
            ui.choose("Pace",listOf("Gentle","Standard","Intensive")){pace->
                ui.choose("Depth",listOf("Overview","Standard","Detailed")){depth->
                    ui.choose("Level",listOf("Unset","Beginner","Intermediate","Advanced")){level->
                        ui.choose("Hints",listOf("On request","Guided")){hints->
                            tutor{preferences(TutorPreferences(null,v[0],v[1],TutorStudySettings(TutorLevel.entries[level],TutorPace.entries[pace],TutorDepth.entries[depth],minutes,TutorHints.entries[hints]),date.getOrNull()),previous?.ref())}
                        }
                    }
                }
            }
        }
    }
    private fun createTopic(subject:LearningEntry, old:LearningEntry?=null){
        val previous=old?.content as? TutorTopic
        val existing=data.tutorEntries().filter{(it.content as? TutorTopic)?.subject==subject.id && it.id!=old?.id}
        ui.fields("Topic",listOf("Topic title" to (previous?.title?:""),"Objectives (one per line)" to (previous?.objectives?.joinToString("\n"){it.label}?:""))){v->
            val labels=v[1].lines().map(String::trim).filter(String::isNotEmpty)
            if(labels.size !in 1..TutorLimits.OBJECTIVES || labels.distinct().size!=labels.size){ui.message("Enter one to twenty distinct objectives");return@fields}
            ui.chooseMany("Prerequisites",existing.map{(it.content as TutorTopic).title},existing.indices.filter{existing[it].id in previous?.prerequisites.orEmpty()}.toSet()){prereq->
                val questions=data.questions
                ui.chooseMany("Attach authored questions",questions.map{(it.content as QuestionDraft).prompt},questions.indices.filter{i->previous?.questions?.any{it.matches(questions[i])}==true}.toSet()){qs->
                    ui.selectSource{source->tutor{
                        val objectives=labels.map{label->previous?.objectives?.firstOrNull{it.label==label}?:TutorObjective(UUID.randomUUID(),label)}
                        topic(TutorTopic(subject.id,v[0],previous?.sequence?:existing.size,TutorTopicLinks(prereq.sorted().map{existing[it].id},objectives,qs.sorted().map{questions[it].ref()}),source),old?.ref())
                    }}
                }
            }
        }
    }
    private fun topic(row:LearningEntry){
        val topic=row.content as TutorTopic
        val lesson=data.tutorEntries().firstOrNull{(it.content as? TutorLesson)?.topic?.id==row.id}
        label(topic.title,24f,true);label(topic.objectives.joinToString("\n"){it.label},17f)
        val blockers=TutorLedger(data.entries).blockers(row.ref())
        if(blockers.isNotEmpty())label("Prerequisites incomplete",17f)
        ui.sourceButton(topic.source)
        val subject=data.entries.firstOrNull{it.id==topic.subject}
        if(subject!=null) action("Edit topic"){ui.confirm("Editing creates a new topic revision; existing lesson and evidence may become stale."){createTopic(subject,row)}}
        action(if(lesson==null)"Author lesson" else "Replace lesson"){authorLesson(row,lesson)}
        if(lesson!=null && (lesson.content as TutorLesson).topic.matches(row))action("Start lesson"){
            if(blockers.isEmpty())change{store.tutor{startLesson(lesson.ref(),false)}}else ui.confirm("Prerequisites incomplete. Explicitly override for this lesson?"){change{store.tutor{startLesson(lesson.ref(),true)}}}
        }
        if(topic.questions.isNotEmpty()&&blockers.isEmpty())action("Start diagnostic"){
            ui.confirm("Start diagnostic with up to ${StudyR4Presentation.quantity(topic.questions.size, "mapped authored question")}? Answers are saved; submit to record evidence."){change{store.tutor{startDiagnostic(row.ref())}}}
        }
        val available=data.cards; val mapping=data.tutorEntries().mapNotNull{it.content as? TutorCardMapping}.firstOrNull{it.topic.matches(row)}
        action("Map recall cards"){ui.chooseMany("Recall cards",available.map{(it.content as LearningCard).draft.front},available.indices.filter{available[it].id in mapping?.cards.orEmpty()}.toSet()){ids->tutor{mapCards(row.ref(),ids.sorted().map{available[it].id})}}}
    }
    private fun authorLesson(row:LearningEntry,old:LearningEntry?){
        val topic=row.content as TutorTopic;val objective=topic.objectives.first()
        val previous=(old?.content as? TutorLesson)?.blocks
        val specs=topic.objectives.map{o->"Explanation: ${o.label}" to (previous?.firstOrNull{it.objective==o.id && it.kind==TutorBlockKind.EXPLANATION}?.text?:"")}
        ui.fields("Authored lesson",specs+listOf("Self-review prompt (optional)" to "","Model answer (optional)" to "","Hint (optional)" to "")){v->
            val questions=data.questions.filter{q->topic.questions.any{it.matches(q)}}
            ui.chooseMany("Include question blocks",questions.map{(it.content as QuestionDraft).prompt}){ids->tutor{
                val blocks=topic.objectives.mapIndexed{i,o->TutorBlock(TutorBlockKind.EXPLANATION,o.id,v[i])}.toMutableList()
                val n=topic.objectives.size
                if(v[n].isNotBlank())blocks.add(TutorBlock(TutorBlockKind.SELF_REVIEW,objective.id,v[n],listOf(v[n+2]).filter{it.isNotBlank()},v[n+1]))
                ids.sorted().forEach{i->blocks.add(TutorBlock(TutorBlockKind.QUESTION,objective.id,"Check understanding",question=questions[i].ref()))}
                lesson(TutorLesson(row.ref(),blocks),old?.ref())
            }}
        }
    }
    private fun lessonScreen(view:TutorLessonView){
        ui.shell("Lesson ${view.cursor+1} / ${view.count}",true);label(view.text,24f)
        fun act(a:TutorLessonAction)=change{store.tutor{lessonAction(view.ref,a)}}
        view.hints.forEach{label("Hint: $it")};if(view.canHint)action("Show hint"){act(TutorLessonAction.Hint)}
        if(view.canReveal)action("Reveal model answer"){act(TutorLessonAction.Reveal)};view.example?.let{label(it)}
        if(view.prompt!=null){label(view.prompt,28f,true);view.options.forEachIndexed{i,s->ui.action(s,i in view.selected){if(!view.checked)act(TutorLessonAction.Select(select(view.selected,i,requireNotNull(view.type))))}};if(!view.checked)action("Check answer"){act(TutorLessonAction.Check)}else{label(if(view.correctness==true)"Correct" else "Incorrect");view.explanation?.let{label(it)}}}
        if(!view.done)action("Acknowledge objective"){act(TutorLessonAction.Acknowledge)}else label("Acknowledged",17f)
        if(view.cursor>0)action("Previous block"){act(TutorLessonAction.Navigate(view.cursor-1))};if(view.cursor+1<view.count)action("Next block"){act(TutorLessonAction.Navigate(view.cursor+1))}
        if(view.readyToFinish)action("Complete lesson"){act(TutorLessonAction.Finish)}
        action("Save & leave"){saveAndLeave()}
        action("Discard lesson progress"){ui.confirm("Discard this active lesson?"){tutor{discardLesson(view.ref)}}}
    }
    private fun diagnosticHistory() {
        ui.shell("Diagnostic history",true)
        val ledger=TutorLedger(data.entries)
        val rows=ledger.history().diagnostics
        if(rows.isEmpty()) label("No submitted diagnostics")
        rows.forEach { row ->
            val topic=data.entries.firstOrNull { it.id==row.topic.id }?.content as? TutorTopic
            action("${topic?.title?:"Topic"} · ${row.score.correct}/${row.score.total} correct") {
                val view=ledger.diagnosticView(row.ref)
                ui.shell("Diagnostic results",true)
                view.prompts.forEachIndexed { i,q ->
                    label(q.prompt,24f,true)
                    label("Your answer: ${q.selected.sorted().joinToString { q.options[it] }.ifEmpty { "Unanswered" }}")
                    label("Correct: ${view.correctChoices[i].sorted().joinToString { q.options[it] }}")
                    label(view.explanations[i])
                }
                action("Back to history"){diagnosticHistory()}
            }
        }
        action("Back to Tutor"){ui.navigate("Tutor")}
    }
    private fun diagnosticScreen(view:TutorDiagnosticView){
        val q=view.prompts[view.cursor];ui.shell("Diagnostic ${view.cursor+1} / ${view.prompts.size}",true);label(q.prompt,28f,true)
        fun answer(indices:Set<Int>,cursor:Int)=change{store.tutor{diagnosticAnswer(view.ref,indices,cursor)}}
        q.options.forEachIndexed{i,s->ui.action(s,i in q.selected){answer(select(q.selected,i,q.type),view.cursor)}}
        action("Clear answer"){answer(emptySet(),view.cursor)}
        if(view.cursor>0)action("Previous question"){answer(q.selected,view.cursor-1)}
        if(view.cursor+1<view.prompts.size)action("Next question"){answer(q.selected,view.cursor+1)}
        action("Submit diagnostic"){ui.confirm("Submit diagnostic answers?"){ui.work({store.tutor{submitDiagnostic(view.ref,now)}}){result->ui.message("Diagnostic: ${result.score?.correct}/${result.score?.total} correct");ui.refresh()}}}
        action("Save & leave"){saveAndLeave()}
        action("Discard diagnostic"){ui.confirm("Discard this active diagnostic?"){tutor{discardDiagnostic(view.ref)}}}
    }
    private fun planner(){
        val today=tutorPlanDate(now,ZoneId.systemDefault().id)
        label("Daily learning plan · ${today.date}",24f,true)
        val suggested=TutorPlannerEngine(data,now,ui.unavailable(data)).preferences(null)?.minutes?:30
        action("Preview plan"){ui.fields("Daily budget",listOf("Minutes (5–180)" to suggested.toString())){v->val budget=v[0].toIntOrNull();if(budget==null||budget !in 5..180)ui.message("Enter 5–180 minutes")else ui.work({val d=store.read();TutorPlannerEngine(d,now,ui.unavailable(d)).preview(today,budget)}){preview=it;planSelection=it.tasks;ui.redraw()}}}
        preview?.let { p ->
            val selection = planSelection
            label("Preview · ${selection.sumOf { it.minutes }} of ${p.budget} minutes",24f,true)
            selection.forEachIndexed { i,task ->
                label("${i+1}. ${taskLabel(task)}")
                if(i>0)action("Move task ${i+1} up"){
                    val reordered=planSelection.toMutableList();java.util.Collections.swap(reordered,i,i-1);planSelection=reordered.toList();ui.redraw()
                }
            }
            label("${p.blocked} blocked · ${p.withoutMaterial} without material · ${p.retained} retained · ${p.omittedOutstanding} omitted",17f)
            action("Choose plan tasks") {
                ui.chooseMany("Select tasks within the budget",p.choices.map(::taskLabel),p.choices.indices.filter { i -> selection.any { it.key()==p.choices[i].key() } }.toSet()) { indices ->
                    val proposed=indices.sorted().map { p.choices[it] }
                    if(runCatching { validatePlanTasks(p.budget,proposed) }.isFailure) ui.message("Choose non-overlapping tasks within your budget")
                    else { planSelection=proposed;ui.redraw() }
                }
            }
            if(selection.isNotEmpty())action("Accept this plan") { ui.confirm("Save this plan as the current plan?") {
                ui.work({store.tutor{acceptPlan(p,selection,now,ui.unavailable(snapshot),tutorPlans(snapshot).isNotEmpty())}}){preview=null;planSelection=emptyList();ui.refresh()}
            }}
        }
        val plans=tutorPlans(data);val latest=plans.firstOrNull()?:return
        val view=TutorPlannerEngine(data,now,ui.unavailable(data)).view(latest)
        label("Accepted ${view.date.date} · ${view.tasks.count{it.status==TutorTaskStatus.COMPLETED}}/${view.tasks.size} completed",24f,true)
        view.tasks.forEach{row->label(taskLabel(row.task),20f,true);label(row.status.name.lowercase(),17f);if(row.status==TutorTaskStatus.PENDING){action("Start task"){launch(view,row)};action("Defer until tomorrow"){tutor{disposition(view.ref,row.index,TutorTaskStatus.DEFERRED,today.date.plusDays(1),now)}};action("Skip task"){ui.confirm("Skip this task?"){tutor{disposition(view.ref,row.index,TutorTaskStatus.SKIPPED,null,now)}}};if(row.task.kind==TutorTaskKind.READING)action("Confirm reading completed"){tutor{disposition(view.ref,row.index,TutorTaskStatus.COMPLETED,null,now)}}}}
        action("Save completed task progress"){tutor{savePlanProgress(now)}}
        label(StudyR4Presentation.quantity(plans.size, "accepted plan revision"),17f)
        if(plans.size>1)action("Plan history"){ui.choose("Accepted plans",plans.map{(it.content as TutorAcceptedPlan).let{p->"${p.date.date} · revision ${p.ordinal}"}}){i->
            val saved=TutorPlannerEngine(data,now,ui.unavailable(data)).view(plans[i]);ui.shell("Accepted plan history",true)
            label("${saved.date.date} · ${saved.budget} minutes",24f,true);saved.tasks.forEach{label(taskLabel(it.task));label(it.status.name.lowercase(),17f)};action("Back to planner"){ui.redraw()}
        }}
    }
    internal fun todayTasks(view: TutorPlanView) {
        view.tasks.take(3).forEach { row ->
            label("${taskLabel(row.task)} · ${row.status.name.lowercase()}",17f)
            if (row.status == TutorTaskStatus.PENDING) action("Start ${row.index + 1}: ${row.task.kind.name.lowercase()}") { launch(view,row) }
        }
    }
    private fun taskLabel(t:TutorPlanTask):String {
        val title=t.topic?.let{r->data.entries.firstOrNull{it.id==r.id}?.content as? TutorTopic}?.title
        return "${t.kind.name.lowercase().replaceFirstChar{it.uppercase()}}${title?.let{" · $it"}?:""} · ${StudyR4Presentation.quantity(t.targets.size, "item")} · ${t.minutes} min"
    }
    private fun launch(view:TutorPlanView,row:TutorPlanTaskView){
        ui.work({store.tutor{planTask(view.ref,row.index,now,ui.unavailable(snapshot))}}){task->
            val entries=task.targets.mapNotNull{ref->data.entries.firstOrNull{ref.matches(it)}}
            when(task.kind){
                TutorTaskKind.REVIEW->beginReview(entries)
                TutorTaskKind.PRACTICE->beginPractice(entries)
                TutorTaskKind.LESSON->change{store.tutor{startLesson(task.targets.single(),false)}}
                TutorTaskKind.DIAGNOSTIC->change{store.tutor{startDiagnostic(requireNotNull(task.topic),task.targets)}}
                TutorTaskKind.READING->{val anchor=(entries.singleOrNull()?.content as? TutorTopic)?.source;if(anchor==null)ui.message("Reading source unavailable")else ui.openSource(anchor)}
            }
        }
    }
    private fun <T> window(rows:List<T>,show:(T)->Unit){
        val start=index.coerceAtMost((rows.size-1).coerceAtLeast(0)/8*8)
        rows.drop(start).take(8).forEach(show)
        if(start>0)action("Previous 8"){index=(start-8).coerceAtLeast(0);ui.redraw()}
        if(start+8<rows.size)action("Next 8"){index=start+8;ui.redraw()}
    }
}
