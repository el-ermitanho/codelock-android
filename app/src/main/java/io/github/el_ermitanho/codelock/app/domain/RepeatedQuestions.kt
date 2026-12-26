package io.github.el_ermitanho.codelock.app.domain

/** Una pregunta suelta de versiones anteriores y la del libro que pregunta lo mismo. */
data class RepeatedQuestion(val topic: String, val statement: String, val bookStatement: String)

/**
 * Preguntas del banco inicial que ya estaban en un libro. Se quitaron del banco; en los celulares que
 * las tenían, se borran y su historial pasa a la del libro.
 */
object RepeatedQuestions {
    /** El grupo que une las preguntas que no vienen de un libro. */
    const val GENERAL = "Preguntas generales"

    val ALL = listOf(
        general("Programación", "¿Qué significa que una función sea \"pura\"?", "¿Qué es una función pura?"),
        general(
            "Programación",
            "En una función recursiva, ¿qué es el \"caso base\"?",
            "¿Qué necesita toda función recursiva?",
        ),
        general(
            "Programación",
            "¿Qué principio SOLID dice que una clase debería tener una sola razón para cambiar?",
            "¿Qué pide realmente la responsabilidad única?",
        ),
        general(
            "Python",
            "¿Para qué sirve \"with open(...) as f\"?",
            "¿Qué garantiza abrir un archivo con with open(...)?",
        ),
        general("Python", "¿Qué imprime print(3 // 2)?", "¿Cuánto vale 7 // 2 en Python?"),
        general(
            "Python",
            "¿Qué problema tiene declarar def agregar(x, lista=[])?",
            "En Python defines f(x, lista=[]) y la llamas dos veces sin lista. ¿Qué pasa?",
        ),
        general("SQL", "¿Qué cláusula filtra grupos después de un GROUP BY?", "¿Qué diferencia a WHERE de HAVING?"),
        general("SQL", "¿Qué devuelve un LEFT JOIN?", "¿Qué conserva siempre un LEFT JOIN?"),
        general("SQL", "¿Qué diferencia hay entre COUNT(*) y COUNT(columna)?", "¿Qué cuenta COUNT(correo)?"),
        general("Git", "¿Qué diferencia hay entre git fetch y git pull?", "¿A qué dos pasos equivale git pull?"),
        general(
            "Git",
            "Estando en tu rama de trabajo, ¿qué hace \"git rebase main\"?",
            "¿Qué hace git rebase con tus commits propios?",
        ),
        general(
            "HTTP y APIs",
            "¿Qué significa un código 401?",
            "¿Qué debe responder una ruta protegida sin credenciales?",
        ),
    )

    private fun general(topic: String, statement: String, bookStatement: String) =
        RepeatedQuestion(GENERAL + Library.SEPARATOR + topic, statement, bookStatement)
}
