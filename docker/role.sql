-- L'utente con cui gira il backend: proprietario di crm_db e basta. Con un superuser una falla nell'applicazione
-- diventerebbe lettura e scrittura di file ed esecuzione di comandi dentro il container del database.
-- Come init.sql, gira una volta sola, alla creazione del volume.
\getenv app_user DB_USERNAME
\getenv app_password DB_PASSWORD

SELECT :'app_user' <> current_user AS separate \gset
\if :separate
    CREATE ROLE :"app_user" LOGIN PASSWORD :'app_password';
    ALTER DATABASE crm_db OWNER TO :"app_user";
    -- senza password il superuser entra solo dal socket locale:
    --     docker compose exec postgres-db psql -U postgres crm_db
    ALTER ROLE current_user PASSWORD NULL;
\endif
