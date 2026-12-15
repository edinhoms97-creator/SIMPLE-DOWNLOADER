# Regras do R8/ProGuard para o Simple Downloader.
# O app nao usa reflexao nem bibliotecas de terceiros, entao as regras sao minimas.

# Mantem numero de linha nos stack traces (uteis para diagnostico) sem expor o codigo-fonte.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# O provedor que entrega o APK ao instalador do sistema precisa manter os metodos
# sobrescritos de ContentProvider (openFile/query/getType).
-keep class com.smarted.simpledownloader.install.ApkContentProvider { *; }

# Classes e metodos do modelo usados na (de)serializacao JSON sao acessados diretamente,
# nao ha necessidade de regras adicionais.
