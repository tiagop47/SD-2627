package tp.sd2627.admin;

import java.io.IOException;
import java.util.List;

import tp.sd2627.dominio.Estado;
import tp.sd2627.protocolo.ErroPedido;

/**
 * O objeto remoto, no processo do servidor. Cada método só chama o método correspondente
 * do Estado: não guarda estado nem repete regras.
 *
 * As chamadas RMI correm em threads do próprio RMI, ao mesmo tempo que as threads TCP.
 * Não é preciso sincronizar nada aqui: os métodos do Estado já são synchronized, e são os
 * mesmos que as threads TCP usam. É isso que torna o cancelamento atómico face às
 * licitações.
 */
public final class AdminRemoto implements IAdminServico {

    private final Estado estado;

    public AdminRemoto(Estado estado) {
        this.estado = estado;
    }

    @Override
    public List<String> listarLeiloes() {
        return estado.listar();
    }

    @Override
    public List<String> listarSessoes() {
        return estado.sessoesAbertas();
    }

    @Override
    public void cancelar(int id) throws ErroPedido {
        try {
            estado.cancelar(id);
        } catch (IOException e) {
            System.err.println("Cancelamento nao gravado: " + e.getMessage());
            throw new ErroPedido("INTERNO", "falha ao gravar o cancelamento");
        }
    }
}
