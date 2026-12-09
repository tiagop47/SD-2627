package tp.sd2627.dominio;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Um utilizador registado: o nome e o resumo SHA-256 da palavra-passe.
 *
 * A palavra-passe em claro nunca entra no Estado: o Atendedor calcula logo o resumo
 * com {@link #passwordHasher} e é só o resumo que circula, se compara e se grava no histórico.
 * O resumo é guardado em hexadecimal minúsculo (64 caracteres), sem sal: o enunciado
 * pede só o SHA-256.
 */
public final class Utilizador {

    private static final int TAMANHO_RESUMO = 64;

    private final String nome;
    private final String passHash;

    Utilizador(String nome, String passHash) {
        this.nome = nome;
        this.passHash = passHash;
    }

    /** O resumo de uma palavra-passe: SHA-256 dos bytes UTF-8, em hexadecimal minúsculo. */
    public static String passwordHasher(String palavraPasse) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            byte[] hash = sha256.digest(palavraPasse.getBytes(StandardCharsets.UTF_8));

            return hexadecimal(hash);

        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponivel nesta JVM", e);
        }
    }

    /**
     * Diz se um texto tem a forma de um resumo produzido por {@link #passwordHasher}:
     * exatamente 64 dígitos hexadecimais minúsculos. Serve para recusar, no arranque,
     * uma linha do histórico que ficou cortada a meio do resumo.
     */
    static boolean validarHash(String texto) {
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
    boolean confere(String passwordHashed) {
        return this.passHash.equals(passwordHashed);
    }

    private static String hexadecimal(byte[] bytes) {
        StringBuilder texto = new StringBuilder(bytes.length * 2);

        for (byte b : bytes) {
            texto.append(Character.forDigit((b >> 4) & 0xF, 16));
            texto.append(Character.forDigit(b & 0xF, 16));
        }

        return texto.toString();
    }

    public String getNome() {
        return nome;
    }
}
