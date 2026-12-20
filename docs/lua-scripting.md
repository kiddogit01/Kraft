# Scripts Lua dans Kraft Studio

Le composant `Script` est enregistré dans le document `kraft-project` **v2** (v1 lu et migré automatiquement). Un script est attaché à un objet de la scène et le runtime crée une machine virtuelle Lua séparée pour chaque objet scripté.

## Cycle de vie et exemple

Deux fonctions globales sont reconnues : `on_start()` est appelée une fois au démarrage de l'aperçu; `on_update(dt)` est appelée à chaque mise à jour, avec `dt` en secondes (plafonné à 0,25 s).

```lua
local vitesse = 90

function on_start()
    kraft.set_position(0, 1, 0)
end

function on_update(dt)
    kraft.rotate(0, vitesse * dt, 0)
end
```

Le texte est conservé dans le projet. L'état Lua (variables `local`, timers, etc.) est recréé au démarrage de chaque aperçu Play et n'est pas sauvegardé entre les sessions.

## API `kraft`

Les vecteurs sont passés sous la forme de trois nombres, dans l'ordre X, Y, Z. Les getters renvoient trois nombres.

| Fonction | Effet |
|---|---|
| `kraft.translate(dx, dy, dz)` | Ajoute un déplacement à la position. |
| `kraft.set_position(x, y, z)` / `kraft.get_position()` | Définit / lit la position. |
| `kraft.rotate(dx, dy, dz)` | Ajoute une rotation en degrés. |
| `kraft.set_rotation(x, y, z)` / `kraft.get_rotation()` | Définit / lit la rotation en degrés. |
| `kraft.set_scale(x, y, z)` / `kraft.get_scale()` | Définit / lit l'échelle; chaque axe doit rester entre 0,01 et 100. |

## Limites de sécurité et portée

- Source limitée à 64 Kio, 64 scripts actifs au maximum, 512 Kio de mémoire Lua par script et 50 000 instructions par callback.
- Un script qui dépasse son budget ou lève une erreur est désactivé pour le reste de l'aperçu; les autres scripts continuent. Les diagnostics sont affichés dans le viewport.
- Les bibliothèques `io`, `os`, `package`, `debug` et `coroutine` ne sont pas exposées. `load`, `dofile`, `loadfile`, `collectgarbage`, `print`, `pcall` et `xpcall` sont retirés, notamment pour que le budget d'instructions ne puisse pas être intercepté depuis Lua.
- Le runtime n'offre pas encore d'entrée clavier/tactile, de callbacks de collision, d'instanciation d'objets, d'accès aux assets, d'audio, d'accès réseau, ni de débogueur. Cet éditeur multiligne monospace n'a pas de coloration syntaxique ou de complétion.
- L'API JNI et l'écran Compose sont vérifiés par le build Android complet + les tests JVM en CI à chaque push (Phase 2) ; la validation CMake native couvre le moteur C++ (`kraft_scripting_tests`). Ce qui reste hors preuve automatisée : l'exécution du runtime Lua **sur appareil réel**.
