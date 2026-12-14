package ru.senpaisoft.mystat.model

/**
 * Экзамен студента из `progress/operations/student-exams`.
 *
 * Записи с `date == null` (и обычно `mark == 0`) — ещё не сданный экзамен,
 * в блок прошедших такие не попадают.
 */
data class StudentExam(
    val teacher: String?,
    val mark: Int?,
    val mark_type: Int?,
    val date: String?,
    val ex_file_name: String?,
    val id_file: Int?,
    val exam_id: Int?,
    val file_path: String?,
    val comment_teach: String?,
    val need_access: Int?,
    val need_access_stud: Int?,
    val comment_delete_file: String?,
    val spec: String?,
    val attestation_type: Int?,
    val subject_source: Int?,
    val subject_id: Int?
)
