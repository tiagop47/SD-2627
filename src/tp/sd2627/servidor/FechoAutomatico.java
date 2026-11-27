package tp.sd2627.servidor;

import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import tp.sd2627.dominio.Estado;

/**
 * A primeira verificação fecha os leilões que venceram com o servidor parado.
 * As seguintes usam o prazo atual de cada leilão, que pode mudar com o anti-sniping.
 * Os 250 ms são a pausa entre verificações. O agendamento, o acesso ao estado e
 * a escrita no histórico também podem atrasar o fecho.
 */
final class FechoAutomatico implements AutoCloseable {

    private static final long INTERVALO_MS = 250;

    private final ScheduledExecutorService relogio = Executors.newSingleThreadScheduledExecutor(tarefa ->
            new Thread(tarefa, "fecho-automatico"));

    FechoAutomatico(Estado estado) {
        relogio.scheduleWithFixedDelay(() -> fecharVencidos(estado),
                0, INTERVALO_MS,
                TimeUnit.MILLISECONDS);
    }

    // Uma exceção que escape à tarefa impede as verificações seguintes.
    private static void fecharVencidos(Estado estado) {
        try {
            estado.fecharVencidos();

        } catch (IOException e) {
            System.err.println("Fecho automatico: falha a gravar, tenta de novo (" + e.getMessage() + ")");
        } catch (RuntimeException e) {
            System.err.println("Fecho automatico: erro inesperado: " + e);
        }
    }

    @Override
    public void close() {
        relogio.shutdownNow();
    }
}
