package br.edu.ucsal.clima.cadastro;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("isAuthenticated()")
public class CadastroInstitucionalController {
  private record Tipo(String tabela, List<String> campos, List<String> obrigatorios, List<String> referencias) {}
  private static final Map<String, Tipo> TIPOS = Map.of(
    "ogms", new Tipo("ogm", List.of("sigla","nome","email_central","telefone_central","diretor_geral_nome"), List.of("sigla","nome","diretor_geral_nome"), List.of()),
    "dmcs", new Tipo("dmc", List.of("ogm_id","nome","email_central","telefone_central","meteorologista_chefe_nome"), List.of("ogm_id","nome","meteorologista_chefe_nome"), List.of("ogm_id")),
    "redes", new Tipo("rede_monitoramento", List.of("sigla","descricao","dmc_id","meteorologista_responsavel_id"), List.of("sigla","descricao","dmc_id"), List.of("dmc_id","meteorologista_responsavel_id"))
  );
  private final NamedParameterJdbcTemplate db;
  public CadastroInstitucionalController(NamedParameterJdbcTemplate db) { this.db = db; }

  @GetMapping("/catalogos/ogms")
  public List<Map<String,Object>> catalogoOgms() { return db.queryForList("SELECT id,sigla,nome,status FROM ogm WHERE status='ATIVO' ORDER BY nome", Map.of()); }
  @GetMapping("/catalogos/dmcs")
  public List<Map<String,Object>> catalogoDmcs() { return db.queryForList("SELECT id,nome,ogm_id,status FROM dmc WHERE status='ATIVO' ORDER BY nome", Map.of()); }
  @GetMapping("/catalogos/redes")
  public List<Map<String,Object>> catalogoRedes() { return db.queryForList("SELECT id,sigla,descricao,dmc_id,status FROM rede_monitoramento WHERE status='ATIVO' ORDER BY sigla", Map.of()); }

  @GetMapping("/admin/cadastros/{chave}")
  @PreAuthorize("hasRole('ADMINISTRADOR')")
  public List<Map<String,Object>> listar(@PathVariable String chave) {
    Tipo tipo = tipo(chave);
    var lista = db.queryForList("SELECT * FROM " + tipo.tabela() + " ORDER BY data_cadastro DESC LIMIT 300", Map.of());
    if (chave.equals("redes")) for (var item : lista)
      item.put("tipos_monitoramento", db.queryForList("SELECT tipo FROM rede_tipo_monitoramento WHERE rede_id=:id ORDER BY tipo", Map.of("id", item.get("id")), String.class));
    return lista;
  }

  @PostMapping("/admin/cadastros/{chave}")
  @PreAuthorize("hasRole('ADMINISTRADOR')")
  @ResponseStatus(HttpStatus.CREATED)
  @Transactional
  public Map<String,Object> criar(@PathVariable String chave, @RequestBody Map<String,Object> corpo) {
    Tipo tipo = tipo(chave); Map<String,Object> valores = validar(tipo, corpo); UUID id = UUID.randomUUID(); valores.put("id", id);
    List<String> colunas = new ArrayList<>(valores.keySet());
    db.update("INSERT INTO " + tipo.tabela() + " (" + String.join(",", colunas) + ") VALUES (" + String.join(",", colunas.stream().map(c -> ":" + c).toList()) + ")", valores);
    salvarTipos(chave, id, corpo); return obter(tipo, id);
  }

  @PutMapping("/admin/cadastros/{chave}/{id}")
  @PreAuthorize("hasRole('ADMINISTRADOR')")
  @Transactional
  public Map<String,Object> atualizar(@PathVariable String chave, @PathVariable UUID id, @RequestBody Map<String,Object> corpo) {
    Tipo tipo = tipo(chave); obter(tipo, id); Map<String,Object> valores = validar(tipo, corpo); valores.put("id", id);
    db.update("UPDATE " + tipo.tabela() + " SET " + String.join(",", tipo.campos().stream().map(c -> c + " = :" + c).toList()) + ", data_atualizacao=now() WHERE id=:id", valores);
    salvarTipos(chave, id, corpo); return obter(tipo, id);
  }

  @PatchMapping("/admin/cadastros/{chave}/{id}/inativar")
  @PreAuthorize("hasRole('ADMINISTRADOR')")
  @Transactional
  public Map<String,Object> inativar(@PathVariable String chave, @PathVariable UUID id, @RequestBody Map<String,String> corpo) {
    Tipo tipo = tipo(chave); obter(tipo, id); String motivo = Objects.toString(corpo.get("motivo"), "").trim();
    if (motivo.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe o motivo da inativação");
    db.update("UPDATE " + tipo.tabela() + " SET justificativa_inativacao=:motivo,status='INATIVO',data_atualizacao=now() WHERE id=:id", Map.of("id", id, "motivo", motivo));
    return obter(tipo, id);
  }

  @GetMapping("/admin/cadastros/ogms/{id}/coordenadorias")
  @PreAuthorize("hasRole('ADMINISTRADOR')")
  public List<Map<String,Object>> coordenadorias(@PathVariable UUID id) { return db.queryForList("SELECT * FROM ogm_coordenadoria WHERE ogm_id=:id ORDER BY nome", Map.of("id", id)); }
  @PostMapping("/admin/cadastros/ogms/{id}/coordenadorias")
  @PreAuthorize("hasRole('ADMINISTRADOR')")
  @ResponseStatus(HttpStatus.CREATED)
  @Transactional
  public Map<String,Object> adicionarCoordenadoria(@PathVariable UUID id, @RequestBody Map<String,String> body) {
    obter(tipo("ogms"), id); String nome = texto(body, "nome"), nomeado = texto(body, "nomeado");
    UUID cid = UUID.randomUUID(); db.update("INSERT INTO ogm_coordenadoria(id,ogm_id,nome,nomeado) VALUES(:cid,:id,:nome,:nomeado)", Map.of("cid", cid, "id", id, "nome", nome, "nomeado", nomeado));
    return db.queryForMap("SELECT * FROM ogm_coordenadoria WHERE id=:id", Map.of("id", cid));
  }
  @PutMapping("/admin/cadastros/ogms/{id}/coordenadorias/{cid}")
  @PreAuthorize("hasRole('ADMINISTRADOR')")
  @Transactional
  public Map<String,Object> atualizarCoordenadoria(@PathVariable UUID id, @PathVariable UUID cid, @RequestBody Map<String,String> body) {
    String nome = texto(body, "nome"), nomeado = texto(body, "nomeado");
    int n = db.update("UPDATE ogm_coordenadoria SET nome=:nome,nomeado=:nomeado WHERE id=:cid AND ogm_id=:id", Map.of("nome", nome, "nomeado", nomeado, "cid", cid, "id", id));
    if (n == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Coordenadoria não encontrada");
    return db.queryForMap("SELECT * FROM ogm_coordenadoria WHERE id=:cid", Map.of("id", cid));
  }

  private Tipo tipo(String chave) { Tipo tipo = TIPOS.get(chave); if (tipo == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cadastro inexistente"); return tipo; }
  private String texto(Map<String,String> body, String campo) { String valor = Objects.toString(body.get(campo), "").trim(); if (valor.isBlank() || valor.length() > 240) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Campo obrigatório: " + campo); return valor; }
  private Map<String,Object> validar(Tipo tipo, Map<String,Object> entrada) {
    Map<String,Object> valores = new LinkedHashMap<>();
    for (String campo : tipo.campos()) { Object bruto = entrada.get(campo); String texto = bruto == null ? "" : bruto.toString().trim();
      if (tipo.obrigatorios().contains(campo) && texto.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Campo obrigatório: " + campo);
      if (texto.length() > 240) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Campo muito longo: " + campo);
      if (tipo.referencias().contains(campo) && !texto.isBlank()) try { valores.put(campo, UUID.fromString(texto)); } catch (IllegalArgumentException ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Identificador inválido: " + campo); }
      else valores.put(campo, texto.isBlank() ? null : texto);
    } return valores;
  }
  private Map<String,Object> obter(Tipo tipo, UUID id) { var encontrados = db.queryForList("SELECT * FROM " + tipo.tabela() + " WHERE id=:id", Map.of("id", id)); if (encontrados.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Registro não encontrado"); return encontrados.get(0); }
  private void salvarTipos(String chave, UUID id, Map<String,Object> corpo) {
    if (!chave.equals("redes") || !corpo.containsKey("tipos_monitoramento")) return;
    if (!(corpo.get("tipos_monitoramento") instanceof List<?> tipos) || tipos.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipos devem ser uma lista");
    Set<String> permitidos = Set.of("TEMPERATURA","UMIDADE","PRESSAO","VENTO","PRECIPITACAO","RADAR","CONVENCIONAL","OCEANOGRAFICO","ALERTA_DESLIZAMENTO");
    db.update("DELETE FROM rede_tipo_monitoramento WHERE rede_id=:id", Map.of("id", id));
    for (Object item : new HashSet<>(tipos)) { if (!(item instanceof String valor) || !permitidos.contains(valor)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo de monitoramento inválido"); db.update("INSERT INTO rede_tipo_monitoramento(rede_id,tipo) VALUES(:id,:tipo)", Map.of("id", id, "tipo", valor)); }
  }
}
