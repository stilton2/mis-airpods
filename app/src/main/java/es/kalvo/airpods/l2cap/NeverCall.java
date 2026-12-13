// Copiado de CAPod (github.com/d4rken-org/capod, GPL-3.0): common/bluetooth/l2cap/NeverCall.java. Solo cambia el paquete y se quitan logs y @Keep (sin minify).
package es.kalvo.airpods.l2cap;


/**
 * Helper class for ART method size calculation.
 * Methods a() and b() must be adjacent in ART's internal method array.
 * Plain Java (not Kotlin) to avoid synthetic bridge methods from companion objects.
 */

class NeverCall {
    private static void a() { throw new RuntimeException(); }
    private static void b() { throw new RuntimeException(); }
}
