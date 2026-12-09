package tp.sd2627.demo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import tp.sd2627.comum.Consola;

/**
 * Um dos nossos programas (servidor, cliente ou consola) a correr num processo separado,
 * como o docente os correria em terminais diferentes.
 *
 * Cada linha que o processo escreve aparece no ecrã com o nome dele à frente
 * ("[servidor] ...") e fica guardada, para a demonstração poder esperar por ela e
 * confirmar que apareceu.
 */
public final class Processo implements AutoCloseable {

    private final String nome;
    private final Process processo;
    private final Writer entrada;
    private final List<String> linhas = new ArrayList<>();   // protegido por "this"

    private Processo(String nome, Process processo) {
        this.nome = nome;
        this.processo = processo;
        this.entrada = new OutputStreamWriter(processo.getOutputStream(), StandardCharsets.UTF_8);

        Thread leitor = new Thread(this::lerSaida, "saida-" + nome);

        leitor.setDaemon(true);
        leitor.start();
    }

    /** Arranca {@code java <classe> <argumentos>} com o mesmo classpath desta demonstração. */
    public static Processo arrancar(String nome, String classe, List<String> argumentos) throws IOException {
        List<String> comando = new ArrayList<>();
        comando.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        comando.add("-Djava.net.preferIPv4Stack=true");
        comando.add("-cp");
        comando.add(System.getProperty("java.class.path"));
        comando.add(classe);
        comando.addAll(argumentos);

        Process processo = new ProcessBuilder(comando).redirectErrorStream(true).start();

        return new Processo(nome, processo);
    }

    /** Escreve uma linha no teclado do processo. */
    public void escrever(String linha) throws IOException {
        Consola.ECRA.println("  [" + nome + "] < " + linha);

        entrada.write(linha + "\n");
        entrada.flush();
    }

    /** Espera até o processo escrever uma linha com este texto. Devolve false se o tempo acabar. */
    public synchronized boolean esperarPor(String texto, long milissegundos) throws InterruptedException {
        long limite = System.currentTimeMillis() + milissegundos;

        while (!viu(texto)) {
            long falta = limite - System.currentTimeMillis();

            if (falta <= 0) {
                return false;
            }

            wait(falta);
        }

        return true;
    }

    /** Diz se o processo já escreveu alguma linha com este texto. */
    public synchronized boolean viu(String texto) {
        for (String linha : linhas) {
            if (linha.contains(texto)) {
                return true;
            }
        }

        return false;
    }

    /** Quantas linhas com este texto o processo já escreveu. */
    public synchronized int contar(String texto) {
        int quantas = 0;
        for (String linha : linhas) {
            if (linha.contains(texto)) {
                quantas++;
            }
        }

        return quantas;
    }

    /** Espera que o processo termine por si. Devolve false se o tempo acabar. */
    public boolean terminou(long milissegundos) throws InterruptedException {
        return processo.waitFor(milissegundos, TimeUnit.MILLISECONDS);
    }

    private void lerSaida() {
        try (BufferedReader saida = new BufferedReader(
                new InputStreamReader(processo.getInputStream(), StandardCharsets.UTF_8))) {
            String linha;

            while ((linha = saida.readLine()) != null) {
                Consola.ECRA.println("  [" + nome + "] " + linha);

                synchronized (this) {
                    linhas.add(linha);
                    notifyAll();
                }
            }
        } catch (IOException e) {
            // o processo terminou e o pipe fechou
        }
    }

    /**
     * Mata o processo de imediato, sem o deixar arrumar nada: para o servidor é uma
     * queda a sério (a meio de qualquer coisa), que é o que o reinício tem de aguentar.
     */
    @Override
    public void close() {
        processo.destroyForcibly();
        try {
            processo.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();   // não se espera mais; o processo já foi morto
        }
    }
}
