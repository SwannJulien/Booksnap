# Un rôle global, et une portée par rattachement

Chaque compte porte un seul rôle pour toute l'école (`users.role` : `user`, `librarian`, `admin`, `V7`). Ce qu'un bibliothécaire peut toucher sera limité par ses rattachements à une ou plusieurs bibliothèques (une table de liaison), et non par un rôle différent dans chaque bibliothèque ; l'administrateur n'est rattaché à rien et voit tout. Les rattachements ne sont pas encore construits (backlog « Rattachements et portée »).

## Considered Options

- **Un rôle par bibliothèque** (`user_library_role`) : chaque contrôle d'accès aurait besoin d'une bibliothèque de contexte, y compris pour des actions qui n'en ont pas, comme modifier une notice, qui est partagée par toutes les bibliothèques.
