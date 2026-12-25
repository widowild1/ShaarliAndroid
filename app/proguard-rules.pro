# Règles ProGuard/R8 personnalisées si activation de la minification release

# Les annotations de Tink sont optionnelles et absentes à l’exécution.
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
