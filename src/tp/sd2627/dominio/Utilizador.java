package tp.sd2627.dominio;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Um utilizador registado: o nome e o resumo SHA-256 da palavra-passe.
 *
 * A palavra-passe em claro nunca entra no Estado: o Atendedor calcula logo o resumo
 * com {@link #resumo} e é só o resumo que circula, se compara e se grava no histórico.
 * O resumo é guardado em hexadecimal minúsculo (64 caracteres), sem sal: o enunciado
 * pede só o SHA-256.
 */
public final class Utilizador {

    private static final int TAMANHO_RESUMO = 64;

    private final String nome;
    private final String resumo;

    Utilizador(String nome, String resumo) {
        this.nome = nome;
        this.resumo = resumo;
    }

    /** O resumo de uma palavra-passe: SHA-256 dos bytes UTF-8, em hexadecimal minúsculo. */
    public static String resumo(String palavraPasse) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            byte[] hash = sha256.digest(palavraPasse.getBytes(StandardCharsets.UTF_8));

            return HexFormat.of().formatHex(hash);   // 32 bytes -> 64 dígitos hexadecimais minúsculos

        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponivel nesta JVM", e);
        }
    }

    /**
     * Diz se um texto tem a forma de um resumo produzido por {@link #resumo}:
     * exatamente 64 dígitos hexadecimais minúsculos. Serve para recusar, no arranque,
     * uma linha do histórico que ficou cortada a meio do resumo.
     */
    static boolean resumoValido(String texto) {
        if (texto.length() != TAMANHO_RESUMO) {
            return false;
        }

        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            boolean hexadecimal = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');

            if (!hexadecimal) {
                return false;
            }
        }

        return true;
    }

    /** Compara o resumo de uma tentativa de LOGIN com o resumo guardado. */
    boolean confere(String resumoTentativa) {
        return this.resumo.equals(resumoTentativa);
    }

    public String getNome() {
        return nome;
    }
}
