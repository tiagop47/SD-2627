package tp.sd2627.persistencia;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Implementação do contrato GestorFicheiros para um ficheiro de texto UTF-8.
 *
 * É o único ficheiro do projeto que abre, lê e escreve no disco. Regras:
 *   - escrita sempre no fim (acrescenta, nunca apaga), entregue ao sistema operativo
 *     antes de regressar;
 *   - se uma escrita falhar a meio, os bytes que já entraram são cortados, para a
 *     linha seguinte não ficar colada a um pedaço (ver acrescentar);
 *   - o ficheiro é criado se não existir (primeira execução);
 *   - ao abrir, uma última linha sem '\n' (servidor morreu a gravar) é descartada;
 *   - ler devolve o que estiver no disco agora (mesmo se nunca se escreveu nada);
 *   - só um servidor de cada vez usa o histórico (ver reservar).
 *
 * Não tem synchronized: só é usado pelo Historico, que só é chamado de dentro dos
 * métodos synchronized do Estado. A região crítica é uma só, a do Estado.
 */
public final class FicheiroTexto implements IGestorFicheiros {

    private final Path caminho;
    private final FileChannel reserva;
    private final FileChannel canal;

    /** Uma escrita falhou e não se conseguiu cortar o pedaço que ficou: não se escreve mais. */
    private boolean bloqueado = false;

    public FicheiroTexto(Path caminho) throws IOException {
        this.caminho = caminho;
        // Primeiro a reserva: um segundo servidor não pode chegar a cortar nem a escrever.
        this.reserva = reservar(caminho);
        // Tem de ser antes de começar a escrever: senão escrevia-se colado à linha cortada.
        descartarLinhaIncompleta(caminho);

        this.canal = FileChannel.open(caminho, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        canal.position(canal.size());   // escreve-se sempre no fim
    }

    /**
     * Impede dois servidores de usarem o mesmo histórico ao mesmo tempo (por engano, com
     * portos diferentes). Cada um escrevia por cima das linhas do outro e, no reinício,
     * perdiam-se registos que tinham recebido OK.
     *
     * Bloqueia-se um ficheiro à parte (historico.txt.lock), não o próprio histórico: no
     * Windows um bloqueio impede também as leituras, e o arranque lê o histórico. O
     * bloqueio pertence ao processo: se o servidor morrer, o sistema operativo liberta-o,
     * e o .lock que fica no disco não atrapalha o arranque seguinte.
     */
    private static FileChannel reservar(Path caminho) throws IOException {
        Path ficheiroReserva = Path.of(caminho + ".lock");
        FileChannel reserva = FileChannel.open(ficheiroReserva, StandardOpenOption.CREATE, StandardOpenOption.WRITE);

        if (reserva.tryLock() == null) {
            reserva.close();
            throw new IOException("o historico " + caminho + " ja esta a ser usado por outro servidor");
        }

        return reserva;   // o bloqueio dura enquanto este canal estiver aberto
    }

    /**
     * Se o servidor morreu a meio de uma escrita, o ficheiro acaba numa linha sem '\n'.
     * Essa linha nunca recebeu OK (o OK só sai depois do flush da linha inteira), por isso
     * corta-se o ficheiro logo a seguir ao último '\n'.
     *
     * Sem isto, a primeira escrita depois do arranque ficava colada à linha cortada
     * ("REG bob 23f2eaREG ana ...") e perdia-se também esse registo novo.
     *
     * Procurar o byte '\n' é seguro em UTF-8: esse byte nunca aparece dentro de um
     * carácter de vários bytes (por exemplo, o "ó" de "Relógio").
     */
    private static void descartarLinhaIncompleta(Path caminho) throws IOException {
        if (!Files.exists(caminho)) {
            return;
        }

        try (FileChannel canal = FileChannel.open(caminho, StandardOpenOption.READ, StandardOpenOption.WRITE)) {
            long tamanho = canal.size();
            long fimDaUltimaLinhaCompleta = posicaoDepoisDoUltimoFimDeLinha(canal);

            if (fimDaUltimaLinhaCompleta < tamanho) {
                canal.truncate(fimDaUltimaLinhaCompleta);

                System.err.println("Historico: ultima linha estava incompleta e foi descartada ("
                        + (tamanho - fimDaUltimaLinhaCompleta) + " bytes)");
            }
        }
    }

    /** Lê o ficheiro de trás para a frente até encontrar um '\n'. Devolve 0 se não houver nenhum. */
    private static long posicaoDepoisDoUltimoFimDeLinha(FileChannel canal) throws IOException {
        ByteBuffer umByte = ByteBuffer.allocate(1);

        for (long posicao = canal.size() - 1; posicao >= 0; posicao--) {
            umByte.clear();
            canal.read(umByte, posicao);

            if (umByte.get(0) == '\n') {
                return posicao + 1;
            }
        }

        return 0;
    }

    @Override
    public List<String> lerTudo() throws IOException {
        List<String> linhas = new ArrayList<>();

        if (!Files.exists(caminho)) {
            return linhas;
        }

        try (BufferedReader leitor = Files.newBufferedReader(caminho, StandardCharsets.UTF_8)) {
            String linha;
            while ((linha = leitor.readLine()) != null) {
                linhas.add(linha);
            }
        }

        return linhas;
    }

    /**
     * Escreve a linha no fim do ficheiro. O FileChannel não tem buffer no Java: quando o
     * write() regressa, os bytes já foram entregues ao sistema operativo (como o flush).
     *
     * Se a escrita falhar a meio (disco cheio, por exemplo), pode ter ficado um pedaço da
     * linha no ficheiro. A linha seguinte ficava colada a ele ("LIC 1 3 150 anaLIC 1 3 ...")
     * e, no arranque, essa linha estragada levava consigo uma licitação que recebeu OK.
     * Por isso corta-se o ficheiro de volta ao tamanho de antes. Se nem isso der, não se
     * aceita mais nenhuma escrita: o Estado responde ERRO INTERNO em vez de OK.
     */
    @Override
    public void acrescentar(String linha) throws IOException {
        if (bloqueado) {
            throw new IOException("historico bloqueado: uma escrita anterior falhou a meio");
        }

        long tamanhoAntes = canal.position();
        ByteBuffer bytes = ByteBuffer.wrap(linha.getBytes(StandardCharsets.UTF_8));

        try {
            while (bytes.hasRemaining()) {
                canal.write(bytes);
            }
        } catch (IOException e) {
            desfazerEscrita(tamanhoAntes);
            throw e;
        }
    }

    /** Corta o que uma escrita falhada deixou; se não conseguir, bloqueia as escritas seguintes. */
    private void desfazerEscrita(long tamanhoAntes) {
        try {
            canal.truncate(tamanhoAntes);
            canal.position(tamanhoAntes);
        } catch (IOException e) {
            bloqueado = true;
            System.err.println("Historico: escrita falhou e nao foi possivel desfaze-la ("
                    + e.getMessage() + "); nao se grava mais nada ate reiniciar");
        }
    }

    @Override
    public void close() throws IOException {
        try {
            canal.close();
        } finally {
            reserva.close();   // liberta o histórico para outro servidor
        }
    }
}
