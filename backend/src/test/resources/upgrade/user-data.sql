-- Quello che nel frattempo ha fatto chi usa il programma. Gli id sono scelti a mano per ritrovarli nel test

CREATE FUNCTION pg_temp.type_id(k text) RETURNS uuid LANGUAGE sql AS $$ SELECT id FROM object_type WHERE key = k $$;

INSERT INTO record (id, object_type_id, title, status, data, is_deleted, created_at, updated_at)
SELECT id::uuid, pg_temp.type_id(type), title, status, data::jsonb, deleted, '2026-03-01T10:00:00Z', '2026-03-01T10:00:00Z'
FROM (VALUES
    -- contatti: titolo ricavato dal solo nome, titolo scritto da un altro, solo nome, nel cestino
    ('00000000-0000-0000-0000-000000000001', 'contact', 'Mario', NULL, '{"firstName": "Mario", "lastName": "Rossi", "type": "private"}', false),
    ('00000000-0000-0000-0000-000000000002', 'contact', 'Dott.ssa Bianchi', NULL, '{"firstName": "Lucia", "lastName": "Bianchi"}', false),
    ('00000000-0000-0000-0000-000000000003', 'contact', 'Anna', NULL, '{"firstName": "Anna"}', false),
    ('00000000-0000-0000-0000-000000000004', 'contact', 'Ugo', NULL, '{"firstName": "Ugo", "lastName": "Verdi"}', true),
    -- stati diversi fra colonna e data
    ('00000000-0000-0000-0000-000000000011', 'ticket', 'Riaperto dal cliente', 'open', '{"subject": "Riaperto dal cliente", "status": "closed"}', false),
    ('00000000-0000-0000-0000-000000000012', 'ticket', 'Chiuso dalla scheda', 'pending', '{"subject": "Chiuso dalla scheda", "status": "closed"}', false),
    ('00000000-0000-0000-0000-000000000013', 'ticket', 'Senza stato in data', 'pending', '{"subject": "Senza stato in data"}', false),
    ('00000000-0000-0000-0000-000000000014', 'ticket', 'Stato mai esistito', 'boh', '{"subject": "Stato mai esistito"}', false),
    ('00000000-0000-0000-0000-000000000015', 'opportunity', 'Vinta', 'prospect', '{"name": "Vinta", "stage": "won"}', false),
    -- preventivi: accettato dal link, padre e revisione rotta, revisione già mandata al cliente
    ('00000000-0000-0000-0000-000000000021', 'quote', '2026-1', 'accepted', '{"number": "2026-1", "status": "draft", "sentAt": "2026-03-02T10:00:00Z", "acceptedAt": "2026-03-03T10:00:00Z", "acceptIp": "10.0.0.1"}', false),
    ('00000000-0000-0000-0000-000000000022', 'quote', '2026-2', 'revised', '{"number": "2026-2", "status": "revised", "sentAt": "2026-02-02T10:00:00Z", "acceptedAt": "2026-02-03T10:00:00Z"}', false),
    ('00000000-0000-0000-0000-000000000023', 'quote', '2026-2 (rev)', 'created', '{"number": "2026-2_2", "status": "created", "total": 100, "sentAt": "2026-02-02T10:00:00Z", "acceptedAt": "2026-02-03T10:00:00Z", "acceptIp": "10.0.0.1", "acceptNote": "ok", "previousVersion": "00000000-0000-0000-0000-000000000022"}', false),
    ('00000000-0000-0000-0000-000000000024', 'quote', '2026-3 (rev)', 'created', '{"number": "2026-3_2", "status": "created", "acceptToken": "abc", "sentAt": "2026-03-05T10:00:00Z"}', false),
    -- fatture: solo l'importo a mano, importo e totale delle righe
    -- il promemoria di un rinnovo, di quando i promemoria non dicevano da quale automazione venivano
    ('00000000-0000-0000-0000-000000000041', 'reminder', 'Rinnovo contratto Affitto', NULL, '{"title": "Rinnovo contratto Affitto", "dueAt": "2027-03-03T00:00:00Z", "sourceId": "00000000-0000-0000-0000-000000000040", "sourceObject": "contract"}', false),
    ('00000000-0000-0000-0000-000000000031', 'invoice', 'FT-1', 'sent', '{"number": "FT-1", "status": "sent", "amount": 250.5}', false),
    ('00000000-0000-0000-0000-000000000032', 'invoice', 'FT-2', 'sent', '{"number": "FT-2", "status": "sent", "amount": 1, "total": 122}', false)
) AS r(id, type, title, status, data, deleted);

-- un campo cancellato, uno rinominato, uno aggiunto, una colonna spenta, uno stato chiamato in un altro modo
DELETE FROM field_def WHERE object_type_id = pg_temp.type_id('company') AND key = 'industry';
UPDATE field_def SET label = 'Partita IVA' WHERE object_type_id = pg_temp.type_id('company') AND key = 'vat';
INSERT INTO field_def (id, object_type_id, key, label, type, sort_order, width, required, is_filterable, is_hidden,
                       is_indexed, is_readonly, is_sortable, is_unique, show_in_list)
VALUES (gen_random_uuid(), pg_temp.type_id('contact'), 'nickname', 'Soprannome', 'TEXT', 50, 'full', false, true, false,
        false, false, true, false, true);
UPDATE field_def SET show_in_list = false WHERE object_type_id = pg_temp.type_id('ticket') AND key = 'priority';
UPDATE field_def SET options = jsonb_set(options, '{1,label}', '"Dal cliente"')
WHERE object_type_id = pg_temp.type_id('quote') AND key = 'status';

UPDATE object_type SET label = 'Trattativa', plural_label = 'Trattative' WHERE key = 'opportunity';
INSERT INTO object_type (id, key, label, plural_label, sort_order, is_enabled, is_system, public_form, created_at, updated_at,
                         numbering_padding, numbering_separator, numbering_use_year)
VALUES (gen_random_uuid(), 'boat', 'Barca', 'Barche', 99, true, false, false, now(), now(), 0, '-', false);

UPDATE page SET layout = '{"columns": ["lastName"]}' WHERE key = 'contact:list';

-- un'automazione rinominata, una cancellata, una cambiata, un report e un pagamento tolti, un'aliquota rinominata
UPDATE workflow SET is_active = false, updated_at = created_at + interval '1 day' WHERE name = 'Rinnovo abbonamento tra 7 giorni';
UPDATE workflow SET name = 'Urgenze al capo' WHERE name = 'Ticket urgente → escalation';
DELETE FROM workflow WHERE name = 'Opportunità persa → analisi';
UPDATE workflow SET actions = actions || '[{"type": "notify_user", "target": "owner", "title": "Firmato"}]'
WHERE name = 'Preventivo accettato → Contratto';
DELETE FROM report WHERE title = 'LEAD - Per fonte';
DELETE FROM record WHERE title = 'Carta di credito';
UPDATE record SET title = 'Ordinaria', data = data || '{"name": "Ordinaria"}' WHERE title = 'IVA 22%';

-- un controllo messo a mano da chi gestisce il database: non è un elenco generato e deve restare
ALTER TABLE record ADD CONSTRAINT record_title_check CHECK (length(title) < 1000);

-- chi ha solo rinominato un campo non deve perdere il valore di partenza
UPDATE field_def SET label = 'Tipologia' WHERE object_type_id = pg_temp.type_id('contact') AND key = 'type';

-- due tabelle che la fotografia non ha: il workspace configurato e i permessi di partenza
CREATE TABLE workspace (id uuid PRIMARY KEY, name varchar(255) NOT NULL, brand_color varchar(255) NOT NULL,
                        onboarded boolean NOT NULL, created_at timestamptz NOT NULL);
INSERT INTO workspace VALUES (gen_random_uuid(), 'Officina Rossi', '#0A84FF', true, '2026-01-01T10:00:00Z');
CREATE TABLE permission (id uuid PRIMARY KEY, role_id uuid NOT NULL, resource varchar(255) NOT NULL, can_read boolean NOT NULL,
                         can_write boolean NOT NULL, can_execute boolean NOT NULL, scope varchar(255) NOT NULL,
                         created_at timestamptz NOT NULL);
INSERT INTO permission
SELECT gen_random_uuid(), id, 'page', true, true, false, 'ALL', '2026-01-01T10:00:00Z' FROM role WHERE key = 'agent';

-- un'automazione che girava ogni ora: la stessa notifica più volte, e altre che le somigliano soltanto
CREATE TABLE notification (id uuid PRIMARY KEY, user_id uuid NOT NULL, title varchar(255) NOT NULL, body varchar(255),
                           link varchar(255), read_at timestamptz, created_at timestamptz NOT NULL);
INSERT INTO notification
SELECT ('00000000-0000-0000-0000-' || lpad(n::text, 12, '0'))::uuid, ('00000000-0000-0000-0000-' || lpad(u::text, 12, '0'))::uuid,
       title, body, link, NULL, at::timestamptz
FROM (VALUES (1, 901, 'Fattura scaduta: 7', NULL, NULL, '2026-03-01T06:00:00Z'),
             (2, 901, 'Fattura scaduta: 7', NULL, NULL, '2026-03-01T07:00:00Z'),
             (3, 901, 'Fattura scaduta: 7', NULL, NULL, '2026-03-01T08:00:00Z'),
             (4, 901, 'Fattura scaduta: 7', NULL, '/records/invoice/7', '2026-03-01T06:00:00Z'),
             (5, 901, 'Fattura scaduta: 7', 'Sollecita', NULL, '2026-03-01T06:00:00Z'),
             (6, 902, 'Fattura scaduta: 7', NULL, NULL, '2026-03-01T06:00:00Z'),
             (7, 902, 'Da rivedere', 'Uguale', '/x', '2026-03-01T06:00:00Z'),
             (8, 902, 'Da rivedere', 'Uguale', '/x', '2026-03-01T06:00:00Z')) v (n, u, title, body, link, at);
