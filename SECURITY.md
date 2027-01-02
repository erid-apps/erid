# Seguridad

## Firmas de las versiones

Los tags de versión van anotados y firmados con SSH. El autor usa dos claves, ambas legítimas, en equipos distintos:

| Huella | Tags firmados con ella |
| --- | --- |
| `SHA256:Cq/qpvwmtG/z4onIMuqmhK9CMmsNm6ATTES1NeGHCaI` | `v0.1.0-alpha.1`, `v0.1.0-alpha.2` |
| `SHA256:rMTXZpXB13gruDfNSNpwSCm5j09gLehQEtBNk6IzEX8` | `v0.1.0-alpha.3` |

El cambio en `v0.1.0-alpha.3` fue porque la primera clave no estaba disponible en el equipo donde se preparó. Puede seguir habiendo commits firmados con cualquiera de las dos.

## Cómo verificar un tag

Las dos claves están registradas como claves de firma de [`Angel-Alonso-DS`](https://github.com/Angel-Alonso-DS) en GitHub. Con `curl` y `jq`, desde un clon del repositorio:

```sh
claves=$(mktemp)
curl -fsS https://api.github.com/users/Angel-Alonso-DS/ssh_signing_keys \
  | jq -r '.[] | "erid " + .key' > "$claves"
git -c gpg.ssh.allowedSignersFile="$claves" verify-tag v0.1.0-alpha.3
rm "$claves"
```

Tiene que decir `Good "git" signature` con la huella de la tabla. Compara la huella completa: GitHub muestra las claves que la cuenta tiene hoy, que pueden cambiar.

GitHub también indica si da por buena la firma de un tag:

```sh
ref=$(curl -fsS https://api.github.com/repos/erid-apps/erid/git/ref/tags/v0.1.0-alpha.3 | jq -r .object.sha)
curl -fsS "https://api.github.com/repos/erid-apps/erid/git/tags/$ref" | jq .verification
```
