package tp.sd2627.comum;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * Teclado e ecrã em UTF-8, para os programas de consola (cliente e administração).
 *
 * O System.out do Java 17 escreve no charset do sistema (no Windows, cp1252 ou cp850),
 * e os artigos com acentos apareciam como "Rel�gio". Aqui lê-se e escreve-se sempre
 * em UTF-8; no Windows a consola tem de estar em UTF-8 também: {@code chcp 65001}.
 *
 * Os métodos de PrintStream são synchronized: duas threads (teclado e avisos) podem
 * escrever ao mesmo tempo sem misturar letras de linhas diferentes.
 */
public final class Consola {

    public static final PrintStream ECRA = new PrintStream(System.out, true, StandardCharsets.UTF_8);

    public static BufferedReader teclado() {
        return new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
    }

    /** Lê uma linha do teclado, ignorando um eventual BOM invisível enviado por pipe no PowerShell. */
    public static String lerLinha(BufferedReader teclado) throws IOException {
        String linha = teclado.readLine();
        if (linha != null && linha.startsWith("\uFEFF")) {
            return linha.substring(1);
        }

        return linha;
    }

    /**
     * A mensagem de uma exceção numa só linha, para mostrar a quem usa o programa.
     * As exceções do RMI juntam a causa à mensagem ("...; nested exception is:" e mais
     * uma linha com a classe Java); aqui fica só a primeira parte.
     */
    public static String mensagemCurta(Exception e) {
        String mensagem = String.valueOf(e.getMessage());

        int causa = mensagem.indexOf("; nested exception");

        if (causa != -1) {
            mensagem = mensagem.substring(0, causa);
        }

        int fimDaLinha = mensagem.indexOf('\n');
        if (fimDaLinha != -1) {
            mensagem = mensagem.substring(0, fimDaLinha);
        }

        return mensagem.trim();
    }

    private Consola() {
    }
}
