-- Il database come lo creava la versione prima delle migrazioni dei dati, esportato con pg_dump: solo le tabelle che
-- quelle migrazioni toccano, con i CHECK generati sulle colonne enum e tutto quello che i seeder mettevano da soli.
-- È una fotografia: non si aggiorna quando cambia il seed

CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE TABLE public.field_def (
    id uuid NOT NULL,
    config jsonb,
    default_value jsonb,
    description character varying(255),
    icon character varying(255),
    is_filterable boolean NOT NULL,
    is_hidden boolean NOT NULL,
    is_indexed boolean NOT NULL,
    is_readonly boolean NOT NULL,
    is_sortable boolean NOT NULL,
    is_unique boolean NOT NULL,
    key character varying(255) NOT NULL,
    label character varying(255) NOT NULL,
    max real,
    min real,
    options jsonb,
    pattern character varying(255),
    placeholder character varying(255),
    required boolean NOT NULL,
    section character varying(255),
    show_in_list boolean NOT NULL,
    sort_order integer NOT NULL,
    step real,
    type character varying(255) NOT NULL,
    width character varying(255) NOT NULL,
    object_type_id uuid NOT NULL,
    CONSTRAINT field_def_type_check CHECK (((type)::text = ANY ((ARRAY['TEXT'::character varying, 'VARCHAR'::character varying, 'LONGTEXT'::character varying, 'RICHTEXT'::character varying, 'NUMBER'::character varying, 'INTEGER'::character varying, 'BIGINT'::character varying, 'DECIMAL'::character varying, 'FLOAT'::character varying, 'PERCENT'::character varying, 'CURRENCY'::character varying, 'RATING'::character varying, 'DURATION'::character varying, 'DATE'::character varying, 'DATETIME'::character varying, 'TIME'::character varying, 'TIMESTAMP'::character varying, 'BOOLEAN'::character varying, 'SELECT'::character varying, 'MULTISELECT'::character varying, 'TAGS'::character varying, 'EMAIL'::character varying, 'PHONE'::character varying, 'URL'::character varying, 'COLOR'::character varying, 'ICON'::character varying, 'ADDRESS'::character varying, 'GEO'::character varying, 'JSON'::character varying, 'UUID'::character varying, 'AUTONUMBER'::character varying, 'RELATION'::character varying, 'FILE'::character varying, 'IMAGE'::character varying, 'FORMULA'::character varying, 'ROLLUP'::character varying, 'LOOKUP'::character varying, 'USER'::character varying, 'STATUS'::character varying])::text[])))
);

CREATE TABLE public.object_type (
    id uuid NOT NULL,
    color character varying(255),
    created_at timestamp(6) with time zone NOT NULL,
    icon character varying(255),
    is_enabled boolean NOT NULL,
    is_system boolean NOT NULL,
    key character varying(255) NOT NULL,
    label character varying(255) NOT NULL,
    numbering_field character varying(255),
    numbering_padding integer DEFAULT 0 NOT NULL,
    numbering_prefix character varying(255),
    numbering_separator character varying(255) DEFAULT '-'::character varying NOT NULL,
    numbering_use_year boolean DEFAULT false NOT NULL,
    plural_label character varying(255) NOT NULL,
    public_form boolean DEFAULT false NOT NULL,
    sort_order integer NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL
);

CREATE TABLE public.page (
    id uuid NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    is_generated boolean NOT NULL,
    is_system boolean NOT NULL,
    key character varying(255) NOT NULL,
    label character varying(255) NOT NULL,
    layout jsonb,
    type character varying(255) NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    object_type_id uuid,
    CONSTRAINT page_type_check CHECK (((type)::text = ANY ((ARRAY['LIST'::character varying, 'BOARD'::character varying, 'DETAIL'::character varying, 'DASHBOARD'::character varying])::text[])))
);

CREATE TABLE public.pdf_template (
    id uuid NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    html text NOT NULL,
    is_system boolean NOT NULL,
    key character varying(64) NOT NULL,
    label character varying(120) NOT NULL,
    margin_mm integer NOT NULL,
    object_key character varying(64) NOT NULL,
    page_size character varying(16) NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL
);

CREATE TABLE public.record (
    id uuid NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    data jsonb NOT NULL,
    is_deleted boolean NOT NULL,
    owner_id uuid,
    status character varying(255),
    title character varying(255) NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    object_type_id uuid NOT NULL
);

CREATE TABLE public.report (
    id uuid NOT NULL,
    folder character varying(255),
    object_key character varying(255) NOT NULL,
    owner_id uuid,
    query jsonb NOT NULL,
    render character varying(255) NOT NULL,
    title character varying(255) NOT NULL,
    CONSTRAINT report_render_check CHECK (((render)::text = ANY ((ARRAY['BAR'::character varying, 'LINE'::character varying, 'PIE'::character varying, 'GRID'::character varying])::text[])))
);

CREATE TABLE public.role (
    id uuid NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    is_system boolean NOT NULL,
    key character varying(255) NOT NULL,
    label character varying(255) NOT NULL
);

CREATE TABLE public.user_preference (
    user_id uuid NOT NULL,
    currency character varying(255) NOT NULL,
    currency_decimals integer NOT NULL,
    date_format character varying(255) NOT NULL,
    decimal_separator character varying(255) NOT NULL,
    group_separator character varying(255) NOT NULL,
    symbol_placement character varying(255) NOT NULL,
    truncate_trailing_zeros boolean NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    CONSTRAINT user_preference_symbol_placement_check CHECK (((symbol_placement)::text = ANY ((ARRAY['BEFORE'::character varying, 'AFTER'::character varying])::text[])))
);

CREATE TABLE public.workflow (
    id uuid NOT NULL,
    actions jsonb,
    conditions jsonb,
    created_at timestamp(6) with time zone NOT NULL,
    description character varying(255),
    graph jsonb,
    is_active boolean NOT NULL,
    name character varying(255) NOT NULL,
    trigger jsonb NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL
);

COPY public.field_def (id, config, default_value, description, icon, is_filterable, is_hidden, is_indexed, is_readonly, is_sortable, is_unique, key, label, max, min, options, pattern, placeholder, required, section, show_in_list, sort_order, step, type, width, object_type_id) FROM stdin;
d9712497-a72b-48ad-aff0-86421b7823e4	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	ab974e38-61b6-4246-8630-c02bbc7d73d2
4b574e49-d605-4343-80ac-ea30e22f3477	\N	\N	\N	\N	t	f	f	f	t	f	vat	P. IVA	\N	\N	\N	\N	\N	f	\N	t	1	\N	TEXT	full	ab974e38-61b6-4246-8630-c02bbc7d73d2
3838e4c4-c291-43c8-9924-6f7d11cd5624	\N	\N	\N	\N	t	f	f	f	t	f	website	Sito web	\N	\N	\N	\N	\N	f	\N	t	2	\N	URL	full	ab974e38-61b6-4246-8630-c02bbc7d73d2
52b5b767-18c2-414a-bc8d-a0b02f7f50ae	\N	\N	\N	\N	t	f	f	f	t	f	email	Email	\N	\N	\N	\N	\N	f	\N	t	3	\N	EMAIL	full	ab974e38-61b6-4246-8630-c02bbc7d73d2
5640c5b4-ef9e-4b69-84da-4fffd38ea995	\N	\N	\N	\N	t	f	f	f	t	f	phone	Telefono	\N	\N	\N	\N	\N	f	\N	t	4	\N	PHONE	full	ab974e38-61b6-4246-8630-c02bbc7d73d2
d2deb39b-9412-4547-b825-f0e914e5fa19	\N	\N	\N	\N	t	f	f	f	t	f	industry	Settore	\N	\N	\N	\N	\N	f	\N	t	5	\N	TEXT	full	ab974e38-61b6-4246-8630-c02bbc7d73d2
ea393072-9197-4682-b7d5-b1caace5d81d	\N	\N	\N	\N	t	f	f	f	t	f	address	Indirizzo	\N	\N	\N	\N	\N	f	\N	t	6	\N	LONGTEXT	full	ab974e38-61b6-4246-8630-c02bbc7d73d2
e3a23572-fa47-4dd1-b2f7-d1916ff4630b	\N	\N	\N	\N	t	f	f	f	t	f	taxCode	Codice fiscale	\N	\N	\N	\N	\N	f	\N	t	7	\N	TEXT	full	ab974e38-61b6-4246-8630-c02bbc7d73d2
b19a2c52-ba0d-4333-80e0-39ed41913dc0	\N	\N	\N	\N	t	f	f	f	t	f	street	Via e civico	\N	\N	\N	\N	\N	f	\N	t	8	\N	TEXT	full	ab974e38-61b6-4246-8630-c02bbc7d73d2
ac39506a-c4d3-4a43-abbf-1952937957da	\N	\N	\N	\N	t	f	f	f	t	f	zipCode	CAP	\N	\N	\N	\N	\N	f	\N	t	9	\N	TEXT	full	ab974e38-61b6-4246-8630-c02bbc7d73d2
bb0c4850-e125-4400-8037-685315dfb8e7	\N	\N	\N	\N	t	f	f	f	t	f	city	Comune	\N	\N	\N	\N	\N	f	\N	t	10	\N	TEXT	full	ab974e38-61b6-4246-8630-c02bbc7d73d2
25d8841c-fb2c-403a-9fb5-f03216d9ac63	\N	\N	\N	\N	t	f	f	f	t	f	province	Provincia (sigla)	\N	\N	\N	\N	\N	f	\N	t	11	\N	TEXT	full	ab974e38-61b6-4246-8630-c02bbc7d73d2
3351adeb-2f61-4c78-98e5-217190077862	\N	\N	\N	\N	t	f	f	f	t	f	country	Nazione (IT, DE...)	\N	\N	\N	\N	\N	f	\N	t	12	\N	TEXT	full	ab974e38-61b6-4246-8630-c02bbc7d73d2
bcacd331-f73f-4706-8036-7df33468e40e	\N	\N	\N	\N	t	f	f	f	t	f	sdiCode	Codice destinatario SDI	\N	\N	\N	\N	\N	f	\N	t	13	\N	TEXT	full	ab974e38-61b6-4246-8630-c02bbc7d73d2
26293db1-c553-4dad-8279-2a3ad60512d4	\N	\N	\N	\N	t	f	f	f	t	f	pec	PEC	\N	\N	\N	\N	\N	f	\N	t	14	\N	EMAIL	full	ab974e38-61b6-4246-8630-c02bbc7d73d2
708ce5ab-8983-4155-9fb7-a5a9335864fa	\N	\N	\N	\N	t	f	f	f	t	f	firstName	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
44d50b68-1c40-4ec3-b83c-5c0e0a7bc21b	\N	\N	\N	\N	t	f	f	f	t	f	lastName	Cognome	\N	\N	\N	\N	\N	f	\N	t	1	\N	TEXT	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
da05f1c9-17d5-48c3-86a5-acfdf6b06f0f	\N	\N	\N	\N	t	f	f	f	t	f	email	Email	\N	\N	\N	\N	\N	f	\N	t	2	\N	EMAIL	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
b43b2646-3dea-4d77-a041-5500f5d834dc	\N	\N	\N	\N	t	f	f	f	t	f	phone	Telefono	\N	\N	\N	\N	\N	f	\N	t	3	\N	PHONE	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
95688acb-ad5c-4d32-b5a8-27ca2884777a	\N	\N	\N	\N	t	f	f	f	t	f	role	Ruolo	\N	\N	\N	\N	\N	f	\N	t	4	\N	TEXT	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
157caf45-a172-4ac4-95e9-ffb98c72ffbb	\N	\N	\N	\N	t	f	f	f	t	f	type	Tipo	\N	\N	[{"label": "Aziendale", "value": "company"}, {"label": "Privato", "value": "private"}]	\N	\N	t	\N	t	5	\N	SELECT	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
01ae2769-55ea-4f06-bf24-7998ab7193c7	{"multiple": false, "targetObject": "company"}	\N	\N	\N	t	f	f	f	t	f	company	Azienda	\N	\N	\N	\N	\N	f	\N	t	6	\N	RELATION	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
a68071fe-57d8-44b3-9ce2-515418cf108f	\N	\N	\N	\N	t	f	f	f	t	f	taxCode	Codice fiscale	\N	\N	\N	\N	\N	f	\N	t	7	\N	TEXT	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
e4095dc3-fe61-49a7-93bf-2870758f7957	\N	\N	\N	\N	t	f	f	f	t	f	street	Via e civico	\N	\N	\N	\N	\N	f	\N	t	8	\N	TEXT	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
05c2a414-4fd0-42b3-841a-7413cda7447a	\N	\N	\N	\N	t	f	f	f	t	f	zipCode	CAP	\N	\N	\N	\N	\N	f	\N	t	9	\N	TEXT	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
d9b8ecc8-0e75-4dba-9262-71a6943965cb	\N	\N	\N	\N	t	f	f	f	t	f	city	Comune	\N	\N	\N	\N	\N	f	\N	t	10	\N	TEXT	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
f4145f8d-f4de-445e-9193-a13ecd5bb689	\N	\N	\N	\N	t	f	f	f	t	f	province	Provincia (sigla)	\N	\N	\N	\N	\N	f	\N	t	11	\N	TEXT	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
032a916d-2e47-4045-9ffe-930ae0fb5201	\N	\N	\N	\N	t	f	f	f	t	f	country	Nazione (IT, DE...)	\N	\N	\N	\N	\N	f	\N	t	12	\N	TEXT	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
0779f36f-52c7-4e6c-bedd-b8f61ada9c15	\N	\N	\N	\N	t	f	f	f	t	f	sdiCode	Codice destinatario SDI	\N	\N	\N	\N	\N	f	\N	t	13	\N	TEXT	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
d8fd79a0-c5d3-4f1f-8d0c-a5c1af2c382b	\N	\N	\N	\N	t	f	f	f	t	f	pec	PEC	\N	\N	\N	\N	\N	f	\N	t	14	\N	EMAIL	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
f78d66b7-cdad-4fbe-adad-cc251e365c2b	\N	\N	\N	\N	t	f	f	f	t	f	consentAt	Consenso marketing il	\N	\N	\N	\N	\N	f	\N	t	15	\N	DATETIME	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
629423a0-5314-4b28-bbb1-4aea59c071cc	\N	\N	\N	\N	t	f	f	f	t	f	consentSource	Provenienza del consenso	\N	\N	\N	\N	\N	f	\N	t	16	\N	TEXT	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
ff5599f0-1e5b-416f-ba61-453e1a3ece8e	\N	\N	\N	\N	t	f	f	f	t	f	marketingOptOut	Disiscritto dal marketing	\N	\N	\N	\N	\N	f	\N	t	17	\N	BOOLEAN	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
2b796944-2a03-41a9-b7d3-28a724f728be	\N	\N	\N	\N	t	f	f	f	t	f	marketingOptOutAt	Disiscritto il	\N	\N	\N	\N	\N	f	\N	t	18	\N	DATETIME	full	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
2cdbf734-f2fd-40f5-9493-e4432db572a1	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	b1d31270-c0a4-48e7-91ea-cf16a894252b
ca433319-5d87-42b6-af37-32332f66304d	\N	\N	\N	\N	t	f	f	f	t	f	email	Email	\N	\N	\N	\N	\N	f	\N	t	1	\N	EMAIL	full	b1d31270-c0a4-48e7-91ea-cf16a894252b
11f00034-3c17-4e79-934d-f646c4fcc449	\N	\N	\N	\N	t	f	f	f	t	f	source	Fonte	\N	\N	\N	\N	\N	f	\N	t	2	\N	TEXT	full	b1d31270-c0a4-48e7-91ea-cf16a894252b
f3223e5e-65c6-4df8-9de1-fe393b087850	\N	\N	\N	\N	t	f	f	f	t	f	status	Stato	\N	\N	[{"label": "Nuovo", "value": "new"}, {"label": "Contattato", "value": "contacted"}, {"label": "Qualificato", "value": "qualified"}, {"label": "Perso", "value": "lost"}]	\N	\N	f	\N	t	3	\N	STATUS	full	b1d31270-c0a4-48e7-91ea-cf16a894252b
a454e1f4-9155-4d27-805d-a859fd297047	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	a5af914c-869a-46b5-8ad5-d179562bed9b
8896a40d-e063-442c-9dc4-cb0ef5141048	\N	\N	\N	\N	t	f	f	f	t	f	stages	Fasi	\N	\N	\N	\N	\N	f	\N	t	1	\N	JSON	full	a5af914c-869a-46b5-8ad5-d179562bed9b
e53dda92-9653-44dc-9c8d-840098c45c8f	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	46f5d0f1-5266-45a7-bec8-24f94d4bf99a
162bc906-ce84-4884-b0cb-7911227105a6	\N	\N	\N	\N	t	f	f	f	t	f	amount	Valore	\N	\N	\N	\N	\N	f	\N	t	1	\N	CURRENCY	full	46f5d0f1-5266-45a7-bec8-24f94d4bf99a
6ff68b3c-643f-4412-ac15-28a5dae0b682	\N	\N	\N	\N	t	f	f	f	t	f	stage	Fase	\N	\N	[{"label": "Prospect", "value": "prospect"}, {"label": "Proposta", "value": "proposal"}, {"label": "Negoziazione", "value": "negotiation"}, {"label": "Vinta", "value": "won"}, {"label": "Persa", "value": "lost"}]	\N	\N	f	\N	t	2	\N	STATUS	full	46f5d0f1-5266-45a7-bec8-24f94d4bf99a
3969c504-0b8a-4a7e-a3e0-2930edb55a05	\N	\N	\N	\N	t	f	f	f	t	f	closeDate	Chiusura prevista	\N	\N	\N	\N	\N	f	\N	t	3	\N	DATE	full	46f5d0f1-5266-45a7-bec8-24f94d4bf99a
d1a3b986-653d-4dae-a63b-b4e1c06cc672	\N	\N	\N	\N	t	f	f	f	t	f	number	Numero	\N	\N	\N	\N	\N	f	\N	t	0	\N	TEXT	full	336d5d39-57a4-493d-81c1-b866bde68ed5
4ede138a-7ace-4d30-a196-f5442539bbb8	\N	\N	\N	\N	t	f	f	f	t	f	total	Totale	\N	\N	\N	\N	\N	f	\N	t	1	\N	CURRENCY	full	336d5d39-57a4-493d-81c1-b866bde68ed5
45813792-2bec-442a-ac6d-566cb6344050	\N	\N	\N	\N	t	f	f	f	t	f	status	Stato	\N	\N	[{"label": "Bozza", "value": "draft"}, {"label": "Inviato", "value": "sent"}, {"label": "Accettato", "value": "accepted"}, {"label": "Rifiutato", "value": "rejected"}]	\N	\N	f	\N	t	2	\N	STATUS	full	336d5d39-57a4-493d-81c1-b866bde68ed5
1e556e07-9047-4fe5-af3d-23dcd87e08df	\N	\N	\N	\N	t	f	f	f	t	f	validUntil	Valido fino	\N	\N	\N	\N	\N	f	\N	t	3	\N	DATE	full	336d5d39-57a4-493d-81c1-b866bde68ed5
2acb8f0f-61ee-4e65-845f-32a810692c7e	\N	\N	\N	\N	t	f	f	f	t	f	subject	Soggetto	\N	\N	\N	\N	\N	f	\N	t	4	\N	TEXT	full	336d5d39-57a4-493d-81c1-b866bde68ed5
c3609a90-f7ae-4efa-8af2-8111de93b442	{"multiple": false, "targetObject": "company"}	\N	\N	\N	t	f	f	f	t	f	company	Nome azienda	\N	\N	\N	\N	\N	f	\N	t	5	\N	RELATION	full	336d5d39-57a4-493d-81c1-b866bde68ed5
62504dfc-59cd-407f-9fa6-4a0529d42dc9	{"multiple": false, "targetObject": "opportunity"}	\N	\N	\N	t	f	f	f	t	f	opportunity	Nome opportunità	\N	\N	\N	\N	\N	f	\N	t	6	\N	RELATION	full	336d5d39-57a4-493d-81c1-b866bde68ed5
9416260a-dd4a-4113-87ca-f54ac98669c6	{"multiple": false, "targetObject": "contact"}	\N	\N	\N	t	f	f	f	t	f	contact	Nome contatto	\N	\N	\N	\N	\N	f	\N	t	7	\N	RELATION	full	336d5d39-57a4-493d-81c1-b866bde68ed5
dd78bc44-dd35-44dc-b421-c13fb4ea6d48	{"multiple": false, "targetObject": "payment_method"}	\N	\N	\N	t	f	f	f	t	f	paymentMethod	Modalità di pagamento	\N	\N	\N	\N	\N	f	\N	t	8	\N	RELATION	full	336d5d39-57a4-493d-81c1-b866bde68ed5
28f55429-a525-40cd-82b4-d5b331cf154a	{"multiple": false, "targetObject": "quote"}	\N	\N	\N	t	f	f	f	t	f	previousVersion	Versione precedente	\N	\N	\N	\N	\N	f	\N	t	9	\N	RELATION	full	336d5d39-57a4-493d-81c1-b866bde68ed5
5b527c31-e54d-4b2b-b4ee-8775854ed20f	\N	\N	\N	\N	t	f	f	f	t	f	quoteDate	Data preventivo	\N	\N	\N	\N	\N	f	\N	t	10	\N	DATE	full	336d5d39-57a4-493d-81c1-b866bde68ed5
7c37bb0e-0707-4498-9ee1-735d81de2870	\N	\N	\N	\N	t	f	f	f	t	f	subtotal	Totale parziale	\N	\N	\N	\N	\N	f	\N	t	11	\N	CURRENCY	full	336d5d39-57a4-493d-81c1-b866bde68ed5
f5baeaa7-4b59-40c8-9941-d8c018cc1afd	\N	\N	\N	\N	t	f	f	f	t	f	discountTotal	Sconto	\N	\N	\N	\N	\N	f	\N	t	12	\N	CURRENCY	full	336d5d39-57a4-493d-81c1-b866bde68ed5
02340b6d-e0d0-4ad6-9f9e-ac0fa59daa83	\N	\N	\N	\N	t	f	f	f	t	f	shippingCost	Spese di trasporto	\N	\N	\N	\N	\N	f	\N	t	13	\N	CURRENCY	full	336d5d39-57a4-493d-81c1-b866bde68ed5
a95f5307-b143-4e77-a216-a99fe48b185e	\N	\N	\N	\N	t	f	f	f	t	f	vatTotal	IVA	\N	\N	\N	\N	\N	f	\N	t	14	\N	CURRENCY	full	336d5d39-57a4-493d-81c1-b866bde68ed5
068ce7bb-3ddb-41a2-b73a-3bc642e15162	\N	\N	\N	\N	t	f	f	f	t	f	notes	Note	\N	\N	\N	\N	\N	f	\N	t	15	\N	LONGTEXT	full	336d5d39-57a4-493d-81c1-b866bde68ed5
771194d9-ec64-4852-b71f-d4dec1928894	\N	\N	\N	\N	t	f	f	f	t	f	paymentTerms	Condizioni di pagamento	\N	\N	\N	\N	\N	f	\N	t	16	\N	TEXT	full	336d5d39-57a4-493d-81c1-b866bde68ed5
a6251932-a007-4688-8179-cd67fe9655ff	\N	\N	\N	\N	t	f	f	f	t	f	billingAddress	Indirizzo di fatturazione	\N	\N	\N	\N	\N	f	\N	t	17	\N	LONGTEXT	full	336d5d39-57a4-493d-81c1-b866bde68ed5
0d9c14f7-59f0-4184-810a-f5c473d471bb	\N	\N	\N	\N	t	f	f	f	t	f	shippingAddress	Indirizzo di spedizione	\N	\N	\N	\N	\N	f	\N	t	18	\N	LONGTEXT	full	336d5d39-57a4-493d-81c1-b866bde68ed5
275a0920-d1b0-4b5e-a9f4-0422cf7017d0	\N	\N	\N	\N	t	f	f	f	t	f	sentAt	Inviato al cliente il	\N	\N	\N	\N	\N	f	\N	t	19	\N	DATETIME	full	336d5d39-57a4-493d-81c1-b866bde68ed5
e4cc75ce-26f1-4e78-ace6-aea4103e12fd	\N	\N	\N	\N	t	f	f	f	t	f	acceptedAt	Accettato il	\N	\N	\N	\N	\N	f	\N	t	20	\N	DATETIME	full	336d5d39-57a4-493d-81c1-b866bde68ed5
94eeca8c-ebc4-4936-865d-ca078082782e	\N	\N	\N	\N	t	f	f	f	t	f	acceptNote	Nota del cliente	\N	\N	\N	\N	\N	f	\N	t	21	\N	LONGTEXT	full	336d5d39-57a4-493d-81c1-b866bde68ed5
6c2d5235-77a8-4b76-ba1d-b9642f32d884	\N	\N	\N	\N	t	f	f	f	t	f	acceptIp	IP di accettazione	\N	\N	\N	\N	\N	f	\N	t	22	\N	TEXT	full	336d5d39-57a4-493d-81c1-b866bde68ed5
d9edb9b5-9bb1-4c81-ac0f-366a24bede94	\N	\N	\N	\N	t	f	f	f	t	f	acceptToken	Token del link	\N	\N	\N	\N	\N	f	\N	t	23	\N	TEXT	full	336d5d39-57a4-493d-81c1-b866bde68ed5
96698c18-909b-4be2-b649-bc617766a218	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	51959719-d2c9-4a1e-b340-8122ff67e0cf
4b195c24-65b0-4f33-92a1-690e9d05c807	\N	\N	\N	\N	t	f	f	f	t	f	sku	SKU	\N	\N	\N	\N	\N	f	\N	t	1	\N	TEXT	full	51959719-d2c9-4a1e-b340-8122ff67e0cf
8d46b981-a165-492a-89f7-ab4cae14f83f	\N	\N	\N	\N	t	f	f	f	t	f	price	Prezzo	\N	\N	\N	\N	\N	f	\N	t	2	\N	CURRENCY	full	51959719-d2c9-4a1e-b340-8122ff67e0cf
09b9c639-f610-4659-9473-75b2cdb0e3ca	\N	\N	\N	\N	t	f	f	f	t	f	kind	Tipo	\N	\N	[{"label": "Prodotto", "value": "product"}, {"label": "Servizio", "value": "service"}]	\N	\N	f	\N	t	3	\N	SELECT	full	51959719-d2c9-4a1e-b340-8122ff67e0cf
2b0aead8-96b9-49b0-aff3-414a7ab583ea	\N	\N	\N	\N	t	f	f	f	t	f	title	Titolo	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	f52452a4-2976-4eab-9e6e-45927d97455a
7c0ed105-f495-4183-87bd-1887309a434d	\N	\N	\N	\N	t	f	f	f	t	f	value	Valore	\N	\N	\N	\N	\N	f	\N	t	1	\N	CURRENCY	full	f52452a4-2976-4eab-9e6e-45927d97455a
88b5f057-8f08-45de-9530-aa1c2f2cb2ff	\N	\N	\N	\N	t	f	f	f	t	f	startDate	Inizio	\N	\N	\N	\N	\N	f	\N	t	2	\N	DATE	full	f52452a4-2976-4eab-9e6e-45927d97455a
d3a1772b-d980-4eab-ac0a-4d3bf0605534	\N	\N	\N	\N	t	f	f	f	t	f	endDate	Fine	\N	\N	\N	\N	\N	f	\N	t	3	\N	DATE	full	f52452a4-2976-4eab-9e6e-45927d97455a
a5663ea6-e1fd-44dc-9926-7088455abde7	\N	\N	\N	\N	t	f	f	f	t	f	status	Stato	\N	\N	[{"label": "Attivo", "value": "active"}, {"label": "Scaduto", "value": "expired"}, {"label": "Risolto", "value": "terminated"}]	\N	\N	f	\N	t	4	\N	STATUS	full	f52452a4-2976-4eab-9e6e-45927d97455a
acd16ec7-2da6-4bd1-8699-37e7980e35f8	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	de4750ab-3112-492a-8065-16a913b5635d
eb62eec4-27d4-45b8-a2b8-11985b0c6a5c	\N	\N	\N	\N	t	f	f	f	t	f	status	Stato	\N	\N	[{"label": "Pianificato", "value": "planned"}, {"label": "In corso", "value": "active"}, {"label": "Completato", "value": "done"}]	\N	\N	f	\N	t	1	\N	STATUS	full	de4750ab-3112-492a-8065-16a913b5635d
9dd69afb-d1e7-4747-b08a-5383b8a38528	\N	\N	\N	\N	t	f	f	f	t	f	budget	Budget	\N	\N	\N	\N	\N	f	\N	t	2	\N	CURRENCY	full	de4750ab-3112-492a-8065-16a913b5635d
00a665ee-3eb6-4d3e-bdb4-68706adab5a0	\N	\N	\N	\N	t	f	f	f	t	f	deadline	Scadenza	\N	\N	\N	\N	\N	f	\N	t	3	\N	DATE	full	de4750ab-3112-492a-8065-16a913b5635d
480b2b55-35b9-4b3e-92cc-8570e6c70236	\N	\N	\N	\N	t	f	f	f	t	f	title	Titolo	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	ac7f0d1e-db0c-40d5-b9e1-98070a3c1fa5
da438e93-53cf-48f3-bf82-4db295495456	\N	\N	\N	\N	t	f	f	f	t	f	status	Stato	\N	\N	[{"label": "Da fare", "value": "todo"}, {"label": "In corso", "value": "doing"}, {"label": "Fatto", "value": "done"}]	\N	\N	f	\N	t	1	\N	STATUS	full	ac7f0d1e-db0c-40d5-b9e1-98070a3c1fa5
74faa240-15d0-4c2a-9a50-93509c2f6d5d	\N	\N	\N	\N	t	f	f	f	t	f	priority	Priorità	\N	\N	[{"label": "Bassa", "value": "low"}, {"label": "Media", "value": "medium"}, {"label": "Alta", "value": "high"}]	\N	\N	f	\N	t	2	\N	SELECT	full	ac7f0d1e-db0c-40d5-b9e1-98070a3c1fa5
5e5480eb-2390-45d6-9e4b-a54f6c662d8f	\N	\N	\N	\N	t	f	f	f	t	f	dueDate	Scadenza	\N	\N	\N	\N	\N	f	\N	t	3	\N	DATETIME	full	ac7f0d1e-db0c-40d5-b9e1-98070a3c1fa5
e5ea1a91-5cc5-47a1-ba2e-d5b8c2debeed	\N	\N	\N	\N	t	f	f	f	t	f	assignee	Assegnatario	\N	\N	\N	\N	\N	f	\N	t	4	\N	USER	full	ac7f0d1e-db0c-40d5-b9e1-98070a3c1fa5
a7e918a5-0500-4ea5-85f7-4263e330f448	\N	\N	\N	\N	t	f	f	f	t	f	subject	Oggetto	\N	\N	\N	\N	\N	f	\N	t	0	\N	TEXT	full	dee97017-62e1-48fe-99fe-1931c092cbaf
e9095a7c-358b-43b7-97e6-09403c1150b1	\N	\N	\N	\N	t	f	f	f	t	f	number	Numero	\N	\N	\N	\N	\N	f	\N	t	1	\N	TEXT	full	dee97017-62e1-48fe-99fe-1931c092cbaf
7fff1a58-29cb-4109-89c7-8257353e66a5	\N	\N	\N	\N	t	f	f	f	t	f	description	Descrizione	\N	\N	\N	\N	\N	f	\N	t	2	\N	LONGTEXT	full	dee97017-62e1-48fe-99fe-1931c092cbaf
209b5905-c237-4443-a0d0-d6276ba21602	\N	\N	\N	\N	t	f	f	f	t	f	status	Stato	\N	\N	[{"label": "Aperto", "value": "open"}, {"label": "In attesa", "value": "pending"}, {"label": "Risolto", "value": "resolved"}, {"label": "Chiuso", "value": "closed"}]	\N	\N	f	\N	t	3	\N	STATUS	full	dee97017-62e1-48fe-99fe-1931c092cbaf
2fa4aecc-acd9-4123-8a0b-74b77f2d1b69	\N	\N	\N	\N	t	f	f	f	t	f	priority	Priorità	\N	\N	[{"label": "Bassa", "value": "low"}, {"label": "Media", "value": "medium"}, {"label": "Alta", "value": "high"}, {"label": "Urgente", "value": "urgent"}]	\N	\N	f	\N	t	4	\N	SELECT	full	dee97017-62e1-48fe-99fe-1931c092cbaf
2418b240-ec6a-4bae-911c-179259a7e553	\N	\N	\N	\N	t	f	f	f	t	f	assignee	Assegnatario	\N	\N	\N	\N	\N	f	\N	t	5	\N	USER	full	dee97017-62e1-48fe-99fe-1931c092cbaf
9d331d7f-7d38-49d6-a194-2e9b18de978e	{"multiple": false, "targetObject": "contact"}	\N	\N	\N	t	f	f	f	t	f	contact	Contatto	\N	\N	\N	\N	\N	f	\N	t	6	\N	RELATION	full	dee97017-62e1-48fe-99fe-1931c092cbaf
d8646721-b1b1-4337-8b41-5d087481be81	{"multiple": false, "targetObject": "company"}	\N	\N	\N	t	f	f	f	t	f	company	Azienda	\N	\N	\N	\N	\N	f	\N	t	7	\N	RELATION	full	dee97017-62e1-48fe-99fe-1931c092cbaf
9ed8b08d-9642-4a3b-a27a-3dc71c9ff76b	\N	\N	\N	\N	t	f	f	f	t	f	fromEmail	Email del mittente	\N	\N	\N	\N	\N	f	\N	t	8	\N	EMAIL	full	dee97017-62e1-48fe-99fe-1931c092cbaf
0dea87b0-04b0-48b0-b17f-39d72e258dc1	\N	\N	\N	\N	t	f	f	f	t	f	receivedAt	Ricevuto il	\N	\N	\N	\N	\N	f	\N	t	9	\N	DATETIME	full	dee97017-62e1-48fe-99fe-1931c092cbaf
94616554-1bf6-4699-be52-55a01e298939	\N	\N	\N	\N	t	f	f	f	t	f	threadKey	Codice conversazione	\N	\N	\N	\N	\N	f	\N	t	10	\N	TEXT	full	dee97017-62e1-48fe-99fe-1931c092cbaf
d926339c-c704-4bac-a3e8-2eefd6b8d572	\N	\N	\N	\N	t	f	f	f	t	f	messageId	Message-Id	\N	\N	\N	\N	\N	f	\N	t	11	\N	TEXT	full	dee97017-62e1-48fe-99fe-1931c092cbaf
a47323ab-770b-4403-b96f-a4c68cfcfbb4	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	e4c6ee99-fa1d-4983-871c-e972a98fc573
2c5af6c2-ed17-4110-a25d-3524c02c0031	\N	\N	\N	\N	t	f	f	f	t	f	file	File	\N	\N	\N	\N	\N	f	\N	t	1	\N	FILE	full	e4c6ee99-fa1d-4983-871c-e972a98fc573
c3cfb2ee-b087-4392-80a1-8a1e929ebbe1	\N	\N	\N	\N	t	f	f	f	t	f	category	Categoria	\N	\N	\N	\N	\N	f	\N	t	2	\N	TEXT	full	e4c6ee99-fa1d-4983-871c-e972a98fc573
f200212e-20a8-4c1f-b4b5-0385fa0c6746	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	f78144c0-07e9-4be7-bee3-6fcebb954626
465db294-bfb2-4103-936a-d1b7d233b20a	\N	\N	\N	\N	t	f	f	f	t	f	file	File	\N	\N	\N	\N	\N	f	\N	t	1	\N	FILE	full	f78144c0-07e9-4be7-bee3-6fcebb954626
8642e6a5-84ef-45bb-9832-25afe75bbfb8	\N	\N	\N	\N	t	f	f	f	t	f	tags	Tag	\N	\N	\N	\N	\N	f	\N	t	2	\N	MULTISELECT	full	f78144c0-07e9-4be7-bee3-6fcebb954626
ca545176-0e3f-4f2e-8e9a-e36db5b4010d	\N	\N	\N	\N	t	f	f	f	t	f	subject	Oggetto	\N	\N	\N	\N	\N	f	\N	t	0	\N	TEXT	full	fbbeed78-2227-4b13-997b-f0552d7b2479
36ce49c7-510f-4a49-b1bf-f846b2281594	\N	\N	\N	\N	t	f	f	f	t	f	channel	Canale	\N	\N	[{"label": "Email", "value": "email"}, {"label": "Chiamata", "value": "call"}, {"label": "Meeting", "value": "meeting"}, {"label": "WhatsApp", "value": "whatsapp"}]	\N	\N	f	\N	t	1	\N	SELECT	full	fbbeed78-2227-4b13-997b-f0552d7b2479
189f95b5-5b56-4c67-8bc4-76d472432e54	\N	\N	\N	\N	t	f	f	f	t	f	body	Contenuto	\N	\N	\N	\N	\N	f	\N	t	2	\N	LONGTEXT	full	fbbeed78-2227-4b13-997b-f0552d7b2479
166d112b-75ff-4afc-a6ca-8e46058fe68b	\N	\N	\N	\N	t	f	f	f	t	f	date	Data	\N	\N	\N	\N	\N	f	\N	t	3	\N	DATETIME	full	fbbeed78-2227-4b13-997b-f0552d7b2479
2f7123ec-de83-4fb7-b99a-d500af736b73	\N	\N	\N	\N	t	f	f	f	t	f	title	Titolo	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	61c37028-8441-48f8-9af5-6faf693e4d56
8bcb93a5-7862-4347-bb9f-f3820382d968	\N	\N	\N	\N	t	f	f	f	t	f	start	Inizio	\N	\N	\N	\N	\N	t	\N	t	1	\N	DATETIME	full	61c37028-8441-48f8-9af5-6faf693e4d56
73ce6c29-1368-415f-bd76-e507c5cda7b2	\N	\N	\N	\N	t	f	f	f	t	f	end	Fine	\N	\N	\N	\N	\N	f	\N	t	2	\N	DATETIME	full	61c37028-8441-48f8-9af5-6faf693e4d56
f8298203-913a-4657-9698-e3590e18ba47	\N	\N	\N	\N	t	f	f	f	t	f	location	Luogo	\N	\N	\N	\N	\N	f	\N	t	3	\N	TEXT	full	61c37028-8441-48f8-9af5-6faf693e4d56
fb5fe2f2-64a6-4d3d-b05c-555166a3c65d	\N	\N	\N	\N	t	f	f	f	t	f	externalId	ID esterno (sync)	\N	\N	\N	\N	\N	f	\N	t	4	\N	TEXT	full	61c37028-8441-48f8-9af5-6faf693e4d56
672b8e6d-c101-4f3f-a7d1-03ae58703fea	\N	\N	\N	\N	t	f	f	f	t	f	allDay	Tutto il girono	\N	\N	\N	\N	\N	f	\N	t	5	\N	BOOLEAN	full	61c37028-8441-48f8-9af5-6faf693e4d56
3702e890-8bfa-4d1e-afb4-67bdcef2a4d2	\N	\N	\N	\N	t	f	f	f	t	f	description	Descrizione	\N	\N	\N	\N	\N	f	\N	t	6	\N	LONGTEXT	full	61c37028-8441-48f8-9af5-6faf693e4d56
acee0ba0-bb34-4748-98fb-4db17ad33183	\N	\N	\N	\N	t	f	f	f	t	f	calendarAccount	Calendario di origine	\N	\N	\N	\N	\N	f	\N	t	7	\N	TEXT	full	61c37028-8441-48f8-9af5-6faf693e4d56
c3b7a005-f627-4d69-aa2e-54f23e4f8e9c	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	50fa5a11-0478-406d-a352-e2b5a526e447
5851df70-a837-436e-89c5-33926fb053f0	\N	\N	\N	\N	t	f	f	f	t	f	amount	Importo	\N	\N	\N	\N	\N	f	\N	t	1	\N	CURRENCY	full	50fa5a11-0478-406d-a352-e2b5a526e447
4a60a89b-fc63-4852-88dd-4911228f1faf	\N	\N	\N	\N	t	f	f	f	t	f	interval	Frequenza	\N	\N	[{"label": "Mensile", "value": "monthly"}, {"label": "Annuale", "value": "yearly"}]	\N	\N	f	\N	t	2	\N	SELECT	full	50fa5a11-0478-406d-a352-e2b5a526e447
e643e485-9899-43fe-a10f-b1592b3324a6	\N	\N	\N	\N	t	f	f	f	t	f	renewalDate	Rinnovo	\N	\N	\N	\N	\N	f	\N	t	3	\N	DATE	full	50fa5a11-0478-406d-a352-e2b5a526e447
73e37154-f285-4de1-b469-015672a09a7a	\N	\N	\N	\N	t	f	f	f	t	f	status	Stato	\N	\N	[{"label": "Attivo", "value": "active"}, {"label": "Annullato", "value": "cancelled"}]	\N	\N	f	\N	t	4	\N	STATUS	full	50fa5a11-0478-406d-a352-e2b5a526e447
9a44c979-6aac-4416-8fc8-a7b5bded7010	\N	\N	\N	\N	t	f	f	f	t	f	number	Numero	\N	\N	\N	\N	\N	f	\N	t	0	\N	TEXT	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
445cb783-0bf3-4da9-b3be-c088f6954d79	\N	\N	\N	\N	t	f	f	f	t	f	amount	Importo	\N	\N	\N	\N	\N	f	\N	t	1	\N	CURRENCY	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
fe8b346b-eb4d-4934-9e69-9782c0f508c2	\N	\N	\N	\N	t	f	f	f	t	f	status	Stato	\N	\N	[{"label": "Bozza", "value": "draft"}, {"label": "Inviata", "value": "sent"}, {"label": "Pagata", "value": "paid"}, {"label": "Scaduta", "value": "overdue"}]	\N	\N	f	\N	t	2	\N	STATUS	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
b1a01220-0df2-4844-a8c5-07709818ea50	\N	\N	\N	\N	t	f	f	f	t	f	issueDate	Emissione	\N	\N	\N	\N	\N	f	\N	t	3	\N	DATE	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
4da453c7-2330-4000-bbdd-41a2afd0472e	\N	\N	\N	\N	t	f	f	f	t	f	dueDate	Scadenza	\N	\N	\N	\N	\N	f	\N	t	4	\N	DATE	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
363b77a3-c0be-4a09-98bb-8afddbda480a	{"multiple": false, "targetObject": "company"}	\N	\N	\N	t	f	f	f	t	f	company	Nome azienda	\N	\N	\N	\N	\N	f	\N	t	5	\N	RELATION	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
1df394a0-d06a-4def-ad73-dd71398219fa	{"multiple": false, "targetObject": "contact"}	\N	\N	\N	t	f	f	f	t	f	contact	Contatto (privato)	\N	\N	\N	\N	\N	f	\N	t	6	\N	RELATION	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
35139578-2b46-464c-aa27-d0edac80e370	\N	\N	\N	\N	t	f	f	f	t	f	documentType	Tipo documento	\N	\N	[{"label": "Fattura", "value": "TD01"}, {"label": "Nota di credito", "value": "TD04"}]	\N	\N	f	\N	t	7	\N	SELECT	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
8ccd3e12-e68b-4af4-99d9-ae7629f41e91	{"multiple": false, "targetObject": "invoice"}	\N	\N	\N	t	f	f	f	t	f	originalInvoice	Fattura rettificata	\N	\N	\N	\N	\N	f	\N	t	8	\N	RELATION	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
ef3549f2-087e-416d-818e-a9f3826356fa	{"multiple": false, "targetObject": "sales_order"}	\N	\N	\N	t	f	f	f	t	f	salesOrder	Ordine	\N	\N	\N	\N	\N	f	\N	t	9	\N	RELATION	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
dcbe6bf4-6766-441b-a281-bdff08575485	{"multiple": false, "targetObject": "payment_method"}	\N	\N	\N	t	f	f	f	t	f	paymentMethod	Modalità di pagamento	\N	\N	\N	\N	\N	f	\N	t	10	\N	RELATION	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
f6ff8306-63ec-44e1-8d88-e3f94e1b4c9a	\N	\N	\N	\N	t	f	f	f	t	f	shippingCost	Spese di trasporto	\N	\N	\N	\N	\N	f	\N	t	11	\N	CURRENCY	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
9c3ee9cb-e388-4139-9eb6-c0af622a741c	\N	\N	\N	\N	t	f	f	f	t	f	subtotal	Imponibile	\N	\N	\N	\N	\N	f	\N	t	12	\N	CURRENCY	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
12921794-182e-4709-bb7e-3a7a13da7e68	\N	\N	\N	\N	t	f	f	f	t	f	discountTotal	Sconto	\N	\N	\N	\N	\N	f	\N	t	13	\N	CURRENCY	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
d54bf933-184b-4dff-97b0-8f78192dd754	\N	\N	\N	\N	t	f	f	f	t	f	total	Totale	\N	\N	\N	\N	\N	f	\N	t	14	\N	CURRENCY	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
8e787ec2-bf19-4a5b-bde4-ba0d2b32c85d	\N	\N	\N	\N	t	f	f	f	t	f	vatTotal	IVA	\N	\N	\N	\N	\N	f	\N	t	15	\N	CURRENCY	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
34de4991-57a2-403b-a9c2-0bab76a45f0a	\N	\N	\N	\N	t	f	f	f	t	f	notes	Note	\N	\N	\N	\N	\N	f	\N	t	16	\N	LONGTEXT	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
a0588698-7e11-494b-a54c-68425549ade9	\N	\N	\N	\N	t	f	f	f	t	f	paymentTerms	Condizioni di pagamento	\N	\N	\N	\N	\N	f	\N	t	17	\N	TEXT	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
1bd7bf0c-44cf-4bc7-b0fd-2560c7cc9551	\N	\N	\N	\N	t	f	f	f	t	f	billingAddress	Indirizzo di fatturazione	\N	\N	\N	\N	\N	f	\N	t	18	\N	LONGTEXT	full	e7b0b95c-d6da-485f-82d6-a738a06d5e32
077ad2b6-4e40-4bd7-8f3f-2100e5eb56a2	\N	\N	\N	\N	t	f	f	f	t	f	amount	Importo	\N	\N	\N	\N	\N	t	\N	t	0	\N	CURRENCY	full	d8e5da50-e798-4916-ba27-99fa2c5ae4cf
7a43b613-7028-43f3-8847-a1029166a7e4	\N	\N	\N	\N	t	f	f	f	t	f	method	Metodo	\N	\N	\N	\N	\N	f	\N	t	1	\N	TEXT	full	d8e5da50-e798-4916-ba27-99fa2c5ae4cf
cec6901c-3222-4bd6-9f36-6d0acea90647	\N	\N	\N	\N	t	f	f	f	t	f	date	Data	\N	\N	\N	\N	\N	f	\N	t	2	\N	DATE	full	d8e5da50-e798-4916-ba27-99fa2c5ae4cf
9c37dd94-cd3e-468d-a934-96e440e27992	\N	\N	\N	\N	t	f	f	f	t	f	title	Titolo	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	d9fd406b-f8e2-4521-b154-a073ee734352
7e4bca93-2874-42b0-a042-9a043454150a	\N	\N	\N	\N	t	f	f	f	t	f	dueAt	Quando	\N	\N	\N	\N	\N	t	\N	t	1	\N	DATETIME	full	d9fd406b-f8e2-4521-b154-a073ee734352
e7777454-d009-4bd4-87c6-6ef6ce7f0c71	\N	\N	\N	\N	t	f	f	f	t	f	done	Completato	\N	\N	\N	\N	\N	f	\N	t	2	\N	BOOLEAN	full	d9fd406b-f8e2-4521-b154-a073ee734352
9dd48a51-6f29-418b-81ef-51015a9564d1	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	767d4df6-7d7c-430c-9940-a055b0e19c9e
adb438ee-05cd-49c5-9bdd-085887bcf816	\N	\N	\N	\N	t	f	f	f	t	f	vat	P. IVA	\N	\N	\N	\N	\N	f	\N	t	1	\N	TEXT	full	767d4df6-7d7c-430c-9940-a055b0e19c9e
6e4da5e5-84bf-4a0e-9a1a-71ddaec60791	\N	\N	\N	\N	t	f	f	f	t	f	email	Email	\N	\N	\N	\N	\N	f	\N	t	2	\N	EMAIL	full	767d4df6-7d7c-430c-9940-a055b0e19c9e
d3a99674-8140-49b4-92df-7b4b8d1e9054	\N	\N	\N	\N	t	f	f	f	t	f	phone	Telefono	\N	\N	\N	\N	\N	f	\N	t	3	\N	PHONE	full	767d4df6-7d7c-430c-9940-a055b0e19c9e
ce1f7496-a9d3-4424-8fdd-b724634d5820	\N	\N	\N	\N	t	f	f	f	t	f	website	Sito web	\N	\N	\N	\N	\N	f	\N	t	4	\N	URL	full	767d4df6-7d7c-430c-9940-a055b0e19c9e
f917188d-5ddf-44a4-8c57-9d21de92e90b	\N	\N	\N	\N	t	f	f	f	t	f	address	Indirizzo	\N	\N	\N	\N	\N	f	\N	t	5	\N	LONGTEXT	full	767d4df6-7d7c-430c-9940-a055b0e19c9e
0f0e187d-fc29-46c4-8554-57a3a3482727	\N	\N	\N	\N	t	f	f	f	t	f	notes	Note	\N	\N	\N	\N	\N	f	\N	t	6	\N	LONGTEXT	full	767d4df6-7d7c-430c-9940-a055b0e19c9e
8d712fea-c0d9-45a1-a6ac-9f1acf112a4b	\N	\N	\N	\N	t	f	f	f	t	f	subject	Soggetto	\N	\N	\N	\N	\N	f	\N	t	0	\N	TEXT	full	1f885e29-2a2a-4047-b4ff-da79440a2572
c2b552da-e09c-411a-910a-588e71f4495a	\N	\N	\N	\N	t	f	f	f	t	f	number	Ordine n.	\N	\N	\N	\N	\N	f	\N	t	1	\N	TEXT	full	1f885e29-2a2a-4047-b4ff-da79440a2572
7dcd50c4-3580-4dc9-9e18-5becd4deebf5	{"multiple": false, "targetObject": "company"}	\N	\N	\N	t	f	f	f	t	f	company	Nome Azienda	\N	\N	\N	\N	\N	f	\N	t	2	\N	RELATION	full	1f885e29-2a2a-4047-b4ff-da79440a2572
8e6bc423-a416-4868-afd7-49636937a75a	{"multiple": false, "targetObject": "contact"}	\N	\N	\N	t	f	f	f	t	f	contact	Nome Contatto	\N	\N	\N	\N	\N	f	\N	t	3	\N	RELATION	full	1f885e29-2a2a-4047-b4ff-da79440a2572
ae287594-21d2-4a89-b694-b3d1e6fa3c5a	{"multiple": false, "targetObject": "quote"}	\N	\N	\N	t	f	f	f	t	f	quote	Nome preventivo	\N	\N	\N	\N	\N	f	\N	t	4	\N	RELATION	full	1f885e29-2a2a-4047-b4ff-da79440a2572
d688630d-fc1d-4918-9f7b-0d285f65e90d	\N	\N	\N	\N	t	f	f	f	t	f	status	Stato	\N	\N	[{"label": "Creato", "value": "created"}, {"label": "Confermato", "value": "confirmed"}, {"label": "Spedito", "value": "shipped"}, {"label": "Chiuso", "value": "closed"}, {"label": "Annullato", "value": "cancelled"}]	\N	\N	t	\N	t	5	\N	STATUS	full	1f885e29-2a2a-4047-b4ff-da79440a2572
36f7b649-f3c1-40a3-ba68-4a6d1b8c2657	\N	\N	\N	\N	t	f	f	f	t	f	orderDate	Data ordine	\N	\N	\N	\N	\N	f	\N	t	6	\N	DATE	full	1f885e29-2a2a-4047-b4ff-da79440a2572
756ec5bf-7938-49e3-b46d-0895ac52188c	{"multiple": false, "targetObject": "payment_method"}	\N	\N	\N	t	f	f	f	t	f	paymentMethod	Modalità di pagamento	\N	\N	\N	\N	\N	f	\N	t	7	\N	RELATION	full	1f885e29-2a2a-4047-b4ff-da79440a2572
4dcdd56a-9dbb-40cf-bf4b-b2ea7d31eaee	\N	\N	\N	\N	t	f	f	f	t	f	subtotal	Sub totale	\N	\N	\N	\N	\N	f	\N	t	8	\N	CURRENCY	full	1f885e29-2a2a-4047-b4ff-da79440a2572
2bd5659a-7545-474f-a21d-2dffefd98666	\N	\N	\N	\N	t	f	f	f	t	f	shippingCost	Spese di trasporto	\N	\N	\N	\N	\N	f	\N	t	9	\N	CURRENCY	full	1f885e29-2a2a-4047-b4ff-da79440a2572
5e59f204-efab-4808-9a7c-c5c7e7b1d996	\N	\N	\N	\N	t	f	f	f	t	f	discountTotal	Sconto	\N	\N	\N	\N	\N	f	\N	t	10	\N	CURRENCY	full	1f885e29-2a2a-4047-b4ff-da79440a2572
43ab4c7e-f782-42a0-8509-a707253b3702	\N	\N	\N	\N	t	f	f	f	t	f	vatTotal	IVA	\N	\N	\N	\N	\N	f	\N	t	11	\N	CURRENCY	full	1f885e29-2a2a-4047-b4ff-da79440a2572
349de26b-4f0c-4ead-93f1-5fa41ecff2ac	\N	\N	\N	\N	t	f	f	f	t	f	total	Totale	\N	\N	\N	\N	\N	f	\N	t	12	\N	CURRENCY	full	1f885e29-2a2a-4047-b4ff-da79440a2572
993d6704-36e2-43df-9807-bf742f871451	\N	\N	\N	\N	t	f	f	f	t	f	notes	Note	\N	\N	\N	\N	\N	f	\N	t	13	\N	LONGTEXT	full	1f885e29-2a2a-4047-b4ff-da79440a2572
1c89fce8-ab50-4281-9637-8198cdeab2a1	\N	\N	\N	\N	t	f	f	f	t	f	paymentTerms	Condizioni di pagamento	\N	\N	\N	\N	\N	f	\N	t	14	\N	TEXT	full	1f885e29-2a2a-4047-b4ff-da79440a2572
81421a54-056c-4454-a5ea-218fdb8ca545	\N	\N	\N	\N	t	f	f	f	t	f	billingAddress	Indirizzo di fatturazione	\N	\N	\N	\N	\N	f	\N	t	15	\N	LONGTEXT	full	1f885e29-2a2a-4047-b4ff-da79440a2572
45fc261e-7b97-497a-b90c-65323a09515d	\N	\N	\N	\N	t	f	f	f	t	f	shippingAddress	Indirizzo di spedizione	\N	\N	\N	\N	\N	f	\N	t	16	\N	LONGTEXT	full	1f885e29-2a2a-4047-b4ff-da79440a2572
ca8666ba-e7ae-4628-86f7-b81afd315398	\N	\N	\N	\N	t	f	f	f	t	f	subject	Soggetto	\N	\N	\N	\N	\N	f	\N	t	0	\N	TEXT	full	59fe5eda-379f-4be4-b2c6-ee7703aba2d1
b84a0f44-c4fc-48a4-b956-3e32be25b046	\N	\N	\N	\N	t	f	f	f	t	f	number	DDT n.	\N	\N	\N	\N	\N	f	\N	t	1	\N	TEXT	full	59fe5eda-379f-4be4-b2c6-ee7703aba2d1
4be0f750-0e4f-42fb-b47f-e8c9d796ef98	{"multiple": false, "targetObject": "company"}	\N	\N	\N	t	f	f	f	t	f	company	Nome Azienda	\N	\N	\N	\N	\N	f	\N	t	2	\N	RELATION	full	59fe5eda-379f-4be4-b2c6-ee7703aba2d1
fbf8402a-8e4b-416a-a72b-211f3201356c	{"multiple": false, "targetObject": "sales_order"}	\N	\N	\N	t	f	f	f	t	f	salesOrder	Ordine di riferimento	\N	\N	\N	\N	\N	f	\N	t	3	\N	RELATION	full	59fe5eda-379f-4be4-b2c6-ee7703aba2d1
b643ef52-b845-4d06-b9a5-d92ec7813aa3	\N	\N	\N	\N	t	f	f	f	t	f	date	Data	\N	\N	\N	\N	\N	f	\N	t	4	\N	DATE	full	59fe5eda-379f-4be4-b2c6-ee7703aba2d1
1db9cc7a-dd87-4913-b370-dd8cb8d75cf6	\N	\N	\N	\N	t	f	f	f	t	f	status	Stato	\N	\N	[{"label": "Bozza", "value": "draft"}, {"label": "Spedito", "value": "shipped"}, {"label": "Consegnato", "value": "delivered"}]	\N	\N	f	\N	t	5	\N	STATUS	full	59fe5eda-379f-4be4-b2c6-ee7703aba2d1
dd2ab94f-6e4d-4867-871b-f80671a280d6	\N	\N	\N	\N	t	f	f	f	t	f	carrier	Vettore	\N	\N	\N	\N	\N	f	\N	t	6	\N	TEXT	full	59fe5eda-379f-4be4-b2c6-ee7703aba2d1
9190b22a-c3d3-4af7-a4e6-537c3698579c	\N	\N	\N	\N	t	f	f	f	t	f	shippingCost	Spese di trasporto	\N	\N	\N	\N	\N	f	\N	t	7	\N	CURRENCY	full	59fe5eda-379f-4be4-b2c6-ee7703aba2d1
b16917f8-43be-458d-806f-06d74ea73ce9	\N	\N	\N	\N	t	f	f	f	t	f	packages	Colli	\N	\N	\N	\N	\N	f	\N	t	8	\N	INTEGER	full	59fe5eda-379f-4be4-b2c6-ee7703aba2d1
8c7faae7-99eb-4ac1-820f-ea58b2c436c6	\N	\N	\N	\N	t	f	f	f	t	f	weight	Peso (kg)	\N	\N	\N	\N	\N	f	\N	t	9	\N	DECIMAL	full	59fe5eda-379f-4be4-b2c6-ee7703aba2d1
f79461b0-a20f-4f22-af22-53f193c7725f	\N	\N	\N	\N	t	f	f	f	t	f	notes	Note	\N	\N	\N	\N	\N	f	\N	t	10	\N	LONGTEXT	full	59fe5eda-379f-4be4-b2c6-ee7703aba2d1
90f8f5f1-9a5d-4b38-a630-a1a853ddc5bc	\N	\N	\N	\N	t	f	f	f	t	f	paymentTerms	Condizioni di pagamento	\N	\N	\N	\N	\N	f	\N	t	11	\N	TEXT	full	59fe5eda-379f-4be4-b2c6-ee7703aba2d1
46a3cce4-e255-434b-92c2-371eace221dd	\N	\N	\N	\N	t	f	f	f	t	f	shippingAddress	Indirizzo di spedizione	\N	\N	\N	\N	\N	f	\N	t	12	\N	LONGTEXT	full	59fe5eda-379f-4be4-b2c6-ee7703aba2d1
64fe0708-89c2-49b4-8fb1-c6edcd2961ad	\N	\N	\N	\N	t	f	f	f	t	f	reason	Causale trasporto	\N	\N	\N	\N	\N	f	\N	t	13	\N	TEXT	full	59fe5eda-379f-4be4-b2c6-ee7703aba2d1
415672f0-c30c-45d6-8bcb-e04b846edf9e	\N	\N	\N	\N	t	f	f	f	t	f	subject	Oggetto	\N	\N	\N	\N	\N	f	\N	t	0	\N	TEXT	full	52bd7fef-3dda-4b84-a1a0-54f5ac188ee0
e680ea41-3f78-4dd1-85f5-97900b7f0063	{"multiple": false, "targetObject": "company"}	\N	\N	\N	t	f	f	f	t	f	company	Azienda	\N	\N	\N	\N	\N	f	\N	t	1	\N	RELATION	full	52bd7fef-3dda-4b84-a1a0-54f5ac188ee0
b5ddf098-c57a-43ca-b182-0c235bd4bfef	{"multiple": false, "targetObject": "contact"}	\N	\N	\N	t	f	f	f	t	f	contact	Contatto	\N	\N	\N	\N	\N	f	\N	t	2	\N	RELATION	full	52bd7fef-3dda-4b84-a1a0-54f5ac188ee0
23d2e76f-d567-4449-bbfc-40d69adf3cd1	\N	\N	\N	\N	t	f	f	f	t	f	date	Data visita	\N	\N	\N	\N	\N	f	\N	t	3	\N	DATE	full	52bd7fef-3dda-4b84-a1a0-54f5ac188ee0
359c51f3-2d9f-4ccf-b1f0-b8e6989a1db6	\N	\N	\N	\N	t	f	f	f	t	f	outcome	Esito	\N	\N	\N	\N	\N	f	\N	t	4	\N	LONGTEXT	full	52bd7fef-3dda-4b84-a1a0-54f5ac188ee0
ba9e9639-374a-47c2-bcf0-ed4ec9e93c64	\N	\N	\N	\N	t	f	f	f	t	f	nextStep	Prossimo passo	\N	\N	\N	\N	\N	f	\N	t	5	\N	TEXT	full	52bd7fef-3dda-4b84-a1a0-54f5ac188ee0
7cbf2751-b265-4751-a448-335fdcaca414	\N	\N	\N	\N	t	f	f	f	t	f	assignee	Assegnato a	\N	\N	\N	\N	\N	f	\N	t	6	\N	USER	full	52bd7fef-3dda-4b84-a1a0-54f5ac188ee0
009a271d-9b40-4b3f-a11d-bd96003c61c0	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	4bb230bc-ed46-4b34-b5dc-84791f8655ff
ac5205be-1989-40e7-ab92-5653d9c59171	\N	\N	\N	\N	t	f	f	f	t	f	rate	Aliquota %	\N	\N	\N	\N	\N	t	\N	t	1	\N	PERCENT	full	4bb230bc-ed46-4b34-b5dc-84791f8655ff
44ee6b46-a3a1-49db-a9fe-803b0cf13b85	\N	\N	\N	\N	t	f	f	f	t	f	sdiNature	Natura SDI	\N	\N	\N	\N	\N	f	\N	t	2	\N	TEXT	full	4bb230bc-ed46-4b34-b5dc-84791f8655ff
cd2ba04e-96c2-4eab-b83e-7d382019e415	\N	\N	\N	\N	t	f	f	f	t	f	isDefault	Predefinita	\N	\N	\N	\N	\N	f	\N	t	3	\N	BOOLEAN	full	4bb230bc-ed46-4b34-b5dc-84791f8655ff
8a119ffe-6909-4fb2-8405-9db07d469e4f	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	ea44165e-66d8-411c-866d-1750de318e77
68964b8e-9303-41b2-a2e8-f65c2a72d8e8	\N	\N	\N	\N	t	f	f	f	t	f	days	Giorni	\N	\N	\N	\N	\N	f	\N	t	1	\N	INTEGER	full	ea44165e-66d8-411c-866d-1750de318e77
52a7d57a-ba24-430b-b3ba-70252d060048	\N	\N	\N	\N	t	f	f	f	t	f	sdiCode	Codice SDI	\N	\N	\N	\N	\N	f	\N	t	2	\N	TEXT	full	ea44165e-66d8-411c-866d-1750de318e77
c9a197c5-6823-42df-9d45-70aa2166f950	\N	\N	\N	\N	t	f	f	f	t	f	notes	Note	\N	\N	\N	\N	\N	f	\N	t	3	\N	LONGTEXT	full	ea44165e-66d8-411c-866d-1750de318e77
f02b45ef-551f-4b23-8e2e-075ec8da46a8	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	4ec7d550-1d11-4222-83dc-c46983666305
f1d5f1ea-d259-4f99-811d-fdeabc847c06	\N	\N	\N	\N	t	f	f	f	t	f	currency	Valuta	\N	\N	\N	\N	\N	f	\N	t	1	\N	TEXT	full	4ec7d550-1d11-4222-83dc-c46983666305
e0b53936-c9a5-4f7c-8d96-c0207632e258	\N	\N	\N	\N	t	f	f	f	t	f	validFrom	Valido da	\N	\N	\N	\N	\N	f	\N	t	2	\N	DATE	full	4ec7d550-1d11-4222-83dc-c46983666305
87fdf22e-ee90-4c75-b977-ffe6e9e04d06	\N	\N	\N	\N	t	f	f	f	t	f	validTo	Valido fino a	\N	\N	\N	\N	\N	f	\N	t	3	\N	DATE	full	4ec7d550-1d11-4222-83dc-c46983666305
26e7355f-9e2e-40e2-9f19-ee870b9cce26	\N	\N	\N	\N	t	f	f	f	t	f	isDefault	Predefinito	\N	\N	\N	\N	\N	f	\N	t	4	\N	BOOLEAN	full	4ec7d550-1d11-4222-83dc-c46983666305
26bdd837-f7b8-4e2c-97dd-653e3f72b4d1	{"multiple": false, "targetObject": "price_book"}	\N	\N	\N	t	f	f	f	t	f	priceBook	Listino	\N	\N	\N	\N	\N	f	\N	t	0	\N	RELATION	full	a8360066-ccd1-4613-ab94-e19eae42fb56
6f1907b7-534c-4855-a43a-f736ac1a61a0	{"multiple": false, "targetObject": "product"}	\N	\N	\N	t	f	f	f	t	f	product	Articolo	\N	\N	\N	\N	\N	f	\N	t	1	\N	RELATION	full	a8360066-ccd1-4613-ab94-e19eae42fb56
6acba512-3c27-411b-932e-e1e015db2f8c	\N	\N	\N	\N	t	f	f	f	t	f	price	Prezzo	\N	\N	\N	\N	\N	t	\N	t	2	\N	CURRENCY	full	a8360066-ccd1-4613-ab94-e19eae42fb56
051884d6-2619-4e76-8e2c-5f8862a4d42d	\N	\N	\N	\N	t	f	f	f	t	f	minQuantity	Quantità minima	\N	\N	\N	\N	\N	f	\N	t	3	\N	DECIMAL	full	a8360066-ccd1-4613-ab94-e19eae42fb56
60f15f59-ef6b-4cdf-a6c2-d9d89d9c6317	\N	\N	\N	\N	t	f	f	f	t	f	subject	Oggetto	\N	\N	\N	\N	\N	f	\N	t	0	\N	TEXT	full	c04a5086-0692-4004-ba20-5dd1c7d18652
39bbeb76-5f53-45bc-9616-91611965e886	{"multiple": false, "targetObject": "company"}	\N	\N	\N	t	f	f	f	t	f	company	Azienda	\N	\N	\N	\N	\N	f	\N	t	1	\N	RELATION	full	c04a5086-0692-4004-ba20-5dd1c7d18652
f4cd7c6d-35be-4bc6-89f7-c84c6303efb6	\N	\N	\N	\N	t	f	f	f	t	f	startDate	Inizio	\N	\N	\N	\N	\N	f	\N	t	2	\N	DATE	full	c04a5086-0692-4004-ba20-5dd1c7d18652
ee1ee782-085c-4dc2-a07f-316c267a33c1	\N	\N	\N	\N	t	f	f	f	t	f	endDate	Fine	\N	\N	\N	\N	\N	f	\N	t	3	\N	DATE	full	c04a5086-0692-4004-ba20-5dd1c7d18652
260676e8-385e-4aa8-835b-ab963b42bd29	\N	\N	\N	\N	t	f	f	f	t	f	status	Stato	\N	\N	[{"label": "In corso", "value": "active"}, {"label": "In scadenza", "value": "expiring"}, {"label": "Scaduto", "value": "expired"}, {"label": "Risolto", "value": "terminated"}]	\N	\N	f	\N	t	4	\N	STATUS	full	c04a5086-0692-4004-ba20-5dd1c7d18652
4708f093-3351-4874-9089-b3c7ec3440e1	\N	\N	\N	\N	t	f	f	f	t	f	slaType	Tipo SLA	\N	\N	[{"label": "Ore", "value": "hours"}, {"label": "Numero interventi", "value": "incidents"}, {"label": "Nessuno", "value": "none"}]	\N	\N	f	\N	t	5	\N	SELECT	full	c04a5086-0692-4004-ba20-5dd1c7d18652
b35bb9ac-b36b-4f2d-a253-b2c59d910469	\N	\N	\N	\N	t	f	f	f	t	f	slaHours	Ore SLA	\N	\N	\N	\N	\N	f	\N	t	6	\N	DECIMAL	full	c04a5086-0692-4004-ba20-5dd1c7d18652
6378107a-e5f6-474b-811a-27cc6159d1a7	\N	\N	\N	\N	t	f	f	f	t	f	usedHours	Ore consumate	\N	\N	\N	\N	\N	f	\N	t	7	\N	DECIMAL	full	c04a5086-0692-4004-ba20-5dd1c7d18652
d1527b09-d882-45a0-8dcf-54d9fbbb6d1b	\N	\N	\N	\N	t	f	f	f	t	f	responseHours	Tempo di risposta (h)	\N	\N	\N	\N	\N	f	\N	t	8	\N	DECIMAL	full	c04a5086-0692-4004-ba20-5dd1c7d18652
1f0235ec-57d1-4a16-956e-e715a1837f7e	\N	\N	\N	\N	t	f	f	f	t	f	value	Valore	\N	\N	\N	\N	\N	f	\N	t	9	\N	CURRENCY	full	c04a5086-0692-4004-ba20-5dd1c7d18652
1f915671-a5f5-437a-add5-f248bb98adc2	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	0d00fa61-a149-4f8c-89be-2e4b6816d0a7
1acaa048-ddb0-4f4e-8d7a-f714d18ea853	{"multiple": false, "targetObject": "company"}	\N	\N	\N	t	f	f	f	t	f	company	Cliente	\N	\N	\N	\N	\N	f	\N	t	1	\N	RELATION	full	0d00fa61-a149-4f8c-89be-2e4b6816d0a7
a37aacd2-626c-4a76-9e9b-27a1ee2a3ad2	{"multiple": false, "targetObject": "product"}	\N	\N	\N	t	f	f	f	t	f	product	Articolo	\N	\N	\N	\N	\N	f	\N	t	2	\N	RELATION	full	0d00fa61-a149-4f8c-89be-2e4b6816d0a7
fdb12398-4604-4ae2-82c6-6c4b71ca19cb	\N	\N	\N	\N	t	f	f	f	t	f	serial	Numero di serie	\N	\N	\N	\N	\N	f	\N	t	3	\N	TEXT	full	0d00fa61-a149-4f8c-89be-2e4b6816d0a7
7934d1aa-1708-414c-900f-c3e2af8c1f52	\N	\N	\N	\N	t	f	f	f	t	f	installedAt	Installato il	\N	\N	\N	\N	\N	f	\N	t	4	\N	DATE	full	0d00fa61-a149-4f8c-89be-2e4b6816d0a7
9dec38a7-e9ca-4feb-be7c-83c18472a7e5	\N	\N	\N	\N	t	f	f	f	t	f	warrantyUntil	Garanzia fino a	\N	\N	\N	\N	\N	f	\N	t	5	\N	DATE	full	0d00fa61-a149-4f8c-89be-2e4b6816d0a7
a231cc05-003c-4ded-ada9-cb9d798359b8	\N	\N	\N	\N	t	f	f	f	t	f	status	Stato	\N	\N	[{"label": "Attivo", "value": "active"}, {"label": "In manutenzione", "value": "maintenance"}, {"label": "Dismesso", "value": "dismissed"}]	\N	\N	f	\N	t	6	\N	STATUS	full	0d00fa61-a149-4f8c-89be-2e4b6816d0a7
2ff65288-1d24-43f4-8991-0742c53324f3	\N	\N	\N	\N	t	f	f	f	t	f	title	Titolo	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	9dee46b3-0c87-4749-a28f-fd5beeb651ec
9c83d62c-ed0f-4d3f-bd66-faa20bd44ded	{"multiple": false, "targetObject": "project"}	\N	\N	\N	t	f	f	f	t	f	project	Progetto	\N	\N	\N	\N	\N	f	\N	t	1	\N	RELATION	full	9dee46b3-0c87-4749-a28f-fd5beeb651ec
28ce9c1b-c047-4911-9538-a31722775460	\N	\N	\N	\N	t	f	f	f	t	f	status	Stato	\N	\N	[{"label": "Da fare", "value": "todo"}, {"label": "In corso", "value": "doing"}, {"label": "Bloccato", "value": "blocked"}, {"label": "Fatto", "value": "done"}]	\N	\N	f	\N	t	2	\N	STATUS	full	9dee46b3-0c87-4749-a28f-fd5beeb651ec
d1539c24-c25e-4fd1-a617-68510bfb1647	\N	\N	\N	\N	t	f	f	f	t	f	assignee	Assegnatario	\N	\N	\N	\N	\N	f	\N	t	3	\N	USER	full	9dee46b3-0c87-4749-a28f-fd5beeb651ec
80431859-f222-49c1-bcb1-8d22d0b9ad34	\N	\N	\N	\N	t	f	f	f	t	f	startDate	Inizio	\N	\N	\N	\N	\N	f	\N	t	4	\N	DATE	full	9dee46b3-0c87-4749-a28f-fd5beeb651ec
c0b5bb73-017b-4e30-8e89-cba389e890d3	\N	\N	\N	\N	t	f	f	f	t	f	dueDate	Scadenza	\N	\N	\N	\N	\N	f	\N	t	5	\N	DATE	full	9dee46b3-0c87-4749-a28f-fd5beeb651ec
e5c2edb2-ccb5-4638-b552-dab1276ec081	\N	\N	\N	\N	t	f	f	f	t	f	estimatedHours	Ore stimate	\N	\N	\N	\N	\N	f	\N	t	6	\N	DECIMAL	full	9dee46b3-0c87-4749-a28f-fd5beeb651ec
999f3120-b7a6-475f-a67e-ca6a8d1d3434	\N	\N	\N	\N	t	f	f	f	t	f	progress	Avanzamento	\N	\N	\N	\N	\N	f	\N	t	7	\N	PERCENT	full	9dee46b3-0c87-4749-a28f-fd5beeb651ec
8fb83fe0-43a2-4a41-bb66-907f5265ef30	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	996adb0e-ff1e-4ad2-9ba3-d882b57de6bd
57c90926-b410-4801-b89e-8a0b6bfc17d9	\N	\N	\N	\N	t	f	f	f	t	f	description	Descrizione	\N	\N	\N	\N	\N	f	\N	t	1	\N	LONGTEXT	full	996adb0e-ff1e-4ad2-9ba3-d882b57de6bd
de9dfa94-c5a8-4011-8a60-2f82f0a9cac8	\N	\N	\N	\N	t	f	f	f	t	f	tasks	Compiti	\N	\N	\N	\N	\N	f	\N	t	2	\N	JSON	full	996adb0e-ff1e-4ad2-9ba3-d882b57de6bd
f9ab767a-fe18-4edc-99aa-aa228831940c	\N	\N	\N	\N	t	f	f	f	t	f	description	Descrizione	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	3167ec64-0165-4032-9a17-a1bf1d073189
401eee85-b9b8-4952-8191-1ded34ac83bb	\N	\N	\N	\N	t	f	f	f	t	f	user	Utente	\N	\N	\N	\N	\N	f	\N	t	1	\N	USER	full	3167ec64-0165-4032-9a17-a1bf1d073189
8bd7baef-0e9f-4399-bd51-13230e5b65f0	\N	\N	\N	\N	t	f	f	f	t	f	date	Data	\N	\N	\N	\N	\N	t	\N	t	2	\N	DATE	full	3167ec64-0165-4032-9a17-a1bf1d073189
cb66cb82-622f-4e86-923a-53902d43b994	\N	\N	\N	\N	t	f	f	f	t	f	hours	Ore	\N	\N	\N	\N	\N	t	\N	t	3	\N	DECIMAL	full	3167ec64-0165-4032-9a17-a1bf1d073189
b5e8f88d-8680-441c-9b2c-70df52e0b8fc	\N	\N	\N	\N	t	f	f	f	t	f	billable	Fatturabile	\N	\N	[{"label": "Si'", "value": "yes"}, {"label": "No", "value": "no"}]	\N	\N	f	\N	t	4	\N	SELECT	full	3167ec64-0165-4032-9a17-a1bf1d073189
b315464c-8052-4b8a-bbf1-4dd01a218eb6	\N	\N	\N	\N	t	f	f	f	t	f	hourlyRate	Tariffa oraria	\N	\N	\N	\N	\N	f	\N	t	5	\N	CURRENCY	full	3167ec64-0165-4032-9a17-a1bf1d073189
fd765157-ca04-4532-9481-d9f1d3f33aea	{"multiple": false, "targetObject": "project"}	\N	\N	\N	t	f	f	f	t	f	project	Progetto	\N	\N	\N	\N	\N	f	\N	t	6	\N	RELATION	full	3167ec64-0165-4032-9a17-a1bf1d073189
29a8508f-4ada-48b9-9495-2440b7362777	{"multiple": false, "targetObject": "ticket"}	\N	\N	\N	t	f	f	f	t	f	ticket	Ticket	\N	\N	\N	\N	\N	f	\N	t	7	\N	RELATION	full	3167ec64-0165-4032-9a17-a1bf1d073189
82c08920-4232-4f71-958f-097694858d5f	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	17dc4e08-8c9f-45bb-9b97-a0aa7438bfce
7a850ed4-f996-4b64-a707-2170dab465e4	\N	\N	\N	\N	t	f	f	f	t	f	description	Descrizione	\N	\N	\N	\N	\N	f	\N	t	1	\N	LONGTEXT	full	17dc4e08-8c9f-45bb-9b97-a0aa7438bfce
9038207d-d813-4a8b-86b8-466358de723c	\N	\N	\N	\N	t	f	f	f	t	f	kind	Tipo	\N	\N	[{"label": "Statica", "value": "static"}, {"label": "Dinamica", "value": "dynamic"}]	\N	\N	f	\N	t	2	\N	SELECT	full	17dc4e08-8c9f-45bb-9b97-a0aa7438bfce
fd79f76b-e90f-494f-813c-6adfc5994291	\N	\N	\N	\N	t	f	f	f	t	f	filter	Filtro	\N	\N	\N	\N	\N	f	\N	t	3	\N	JSON	full	17dc4e08-8c9f-45bb-9b97-a0aa7438bfce
bb1f57cd-1388-4146-886f-1cc6dcac4272	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	b16375d5-1375-4007-a360-c9f35f8429e7
634c19cc-202e-47f0-9fac-4351df542b37	\N	\N	\N	\N	t	f	f	f	t	f	subject	Oggetto	\N	\N	\N	\N	\N	f	\N	t	1	\N	TEXT	full	b16375d5-1375-4007-a360-c9f35f8429e7
c4a2f62d-9824-4c40-8311-ae59df499955	\N	\N	\N	\N	t	f	f	f	t	f	body	Corpo	\N	\N	\N	\N	\N	f	\N	t	2	\N	RICHTEXT	full	b16375d5-1375-4007-a360-c9f35f8429e7
00435e07-fa78-457c-9007-958e79624a52	\N	\N	\N	\N	t	f	f	f	t	f	objectKey	Modulo di riferimento	\N	\N	\N	\N	\N	f	\N	t	3	\N	TEXT	full	b16375d5-1375-4007-a360-c9f35f8429e7
1a2b8962-1d6a-4462-ac0a-2dd12f26b8eb	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	e1ba28fc-0bbc-46b7-befe-e172100da183
fefdd08a-1395-42bb-bc98-0fe0dfdaefad	\N	\N	\N	\N	t	f	f	f	t	f	channel	Canale	\N	\N	[{"label": "Email", "value": "email"}, {"label": "Telemarketing", "value": "telemarketing"}]	\N	\N	f	\N	t	1	\N	SELECT	full	e1ba28fc-0bbc-46b7-befe-e172100da183
07c6523e-1f3d-418a-9d74-e04310d89eeb	\N	\N	\N	\N	t	f	f	f	t	f	status	Stato	\N	\N	[{"label": "Bozza", "value": "draft"}, {"label": "Programmata", "value": "scheduled"}, {"label": "In invio", "value": "sending"}, {"label": "Inviata", "value": "sent"}, {"label": "Annullata", "value": "cancelled"}]	\N	\N	f	\N	t	2	\N	STATUS	full	e1ba28fc-0bbc-46b7-befe-e172100da183
9df84155-14f8-4d4b-820e-c8e0dcf76362	{"multiple": false, "targetObject": "marketing_list"}	\N	\N	\N	t	f	f	f	t	f	list	Lista marketing	\N	\N	\N	\N	\N	f	\N	t	3	\N	RELATION	full	e1ba28fc-0bbc-46b7-befe-e172100da183
921f60f0-3318-4da7-b8c0-6310c7247c16	{"multiple": false, "targetObject": "email_template"}	\N	\N	\N	t	f	f	f	t	f	template	Modello Email	\N	\N	\N	\N	\N	f	\N	t	4	\N	RELATION	full	e1ba28fc-0bbc-46b7-befe-e172100da183
6ca1d087-bfc1-4201-8114-96db92c441c3	\N	\N	\N	\N	t	f	f	f	t	f	scheduledAt	Programmata per	\N	\N	\N	\N	\N	f	\N	t	5	\N	DATETIME	full	e1ba28fc-0bbc-46b7-befe-e172100da183
c18bfaaa-4ea1-437b-afdd-33b7a958b629	\N	\N	\N	\N	t	f	f	f	t	f	budget	Budget	\N	\N	\N	\N	\N	f	\N	t	6	\N	CURRENCY	full	e1ba28fc-0bbc-46b7-befe-e172100da183
5a4a5e5c-6948-4e75-a574-b62687b790eb	\N	\N	\N	\N	t	f	f	f	t	f	sentCount	Inviate	\N	\N	\N	\N	\N	f	\N	t	7	\N	INTEGER	full	e1ba28fc-0bbc-46b7-befe-e172100da183
55c84fc2-82b2-4a76-b785-ccb4eb9b1db6	\N	\N	\N	\N	t	f	f	f	t	f	openCount	Aperture	\N	\N	\N	\N	\N	f	\N	t	8	\N	INTEGER	full	e1ba28fc-0bbc-46b7-befe-e172100da183
cfb596cb-81b2-47d3-b8a9-3107403d9683	\N	\N	\N	\N	t	f	f	f	t	f	clickCount	Click	\N	\N	\N	\N	\N	f	\N	t	9	\N	INTEGER	full	e1ba28fc-0bbc-46b7-befe-e172100da183
961f19be-a726-4c2e-8b83-7421ed1bf8a7	\N	\N	\N	\N	t	f	f	f	t	f	name	Nome	\N	\N	\N	\N	\N	t	\N	t	0	\N	TEXT	full	230e1fcc-7035-4bba-ba9a-fc84631cf6fb
0e1422a8-9a2e-431c-8f21-3fbfd1975c02	\N	\N	\N	\N	t	f	f	f	t	f	owner	Responsabile	\N	\N	\N	\N	\N	f	\N	t	1	\N	USER	full	230e1fcc-7035-4bba-ba9a-fc84631cf6fb
993c7104-5095-46c8-a8f3-c48e546b285e	\N	\N	\N	\N	t	f	f	f	t	f	metric	Metrica	\N	\N	[{"label": "Fatturato", "value": "revenue"}, {"label": "Opportunita'", "value": "opportunities"}, {"label": "Lead", "value": "leads"}, {"label": "Personalizzata", "value": "custom"}]	\N	\N	f	\N	t	2	\N	SELECT	full	230e1fcc-7035-4bba-ba9a-fc84631cf6fb
c0713c8b-2766-4011-a109-e4e8da508638	\N	\N	\N	\N	t	f	f	f	t	f	target	Obiettivo	\N	\N	\N	\N	\N	f	\N	t	3	\N	DECIMAL	full	230e1fcc-7035-4bba-ba9a-fc84631cf6fb
4d9cc45f-48f0-4fcf-bcc2-6ca3adedcc96	\N	\N	\N	\N	t	f	f	f	t	f	current	Attuale	\N	\N	\N	\N	\N	f	\N	t	4	\N	DECIMAL	full	230e1fcc-7035-4bba-ba9a-fc84631cf6fb
18276c86-31bd-45b3-85b3-3b9aaf712605	\N	\N	\N	\N	t	f	f	f	t	f	periodStart	Da	\N	\N	\N	\N	\N	f	\N	t	5	\N	DATE	full	230e1fcc-7035-4bba-ba9a-fc84631cf6fb
128a9ef4-5884-4843-b9aa-0ac574cc64f7	\N	\N	\N	\N	t	f	f	f	t	f	periodEnd	A	\N	\N	\N	\N	\N	f	\N	t	6	\N	DATE	full	230e1fcc-7035-4bba-ba9a-fc84631cf6fb
\.

COPY public.object_type (id, color, created_at, icon, is_enabled, is_system, key, label, numbering_field, numbering_padding, numbering_prefix, numbering_separator, numbering_use_year, plural_label, public_form, sort_order, updated_at) FROM stdin;
ab974e38-61b6-4246-8630-c02bbc7d73d2	#0A84FF	2026-12-26 20:23:57.785334+00	building	t	t	company	Azienda	\N	0	\N	-	f	Aziende	f	0	2026-12-26 20:23:57.785366+00
0a3fe46a-f31d-4cc9-a2a2-017de6613ffa	#2DD4FF	2026-12-26 20:23:58.992902+00	user	t	t	contact	Contatto	\N	0	\N	-	f	Contatti	f	1	2026-12-26 20:23:58.992927+00
b1d31270-c0a4-48e7-91ea-cf16a894252b	#F59E0B	2026-12-26 20:23:59.826698+00	target	t	t	lead	Lead	\N	0	\N	-	f	Lead	f	2	2026-12-26 20:23:59.826719+00
a5af914c-869a-46b5-8ad5-d179562bed9b	#8B5CF6	2026-12-26 20:24:00.018334+00	filter	t	t	pipeline	Pipeline	\N	0	\N	-	f	Pipeline	f	3	2026-12-26 20:24:00.018358+00
46f5d0f1-5266-45a7-bec8-24f94d4bf99a	#10B981	2026-12-26 20:24:00.224377+00	trending-up	t	t	opportunity	Opportunità	\N	0	\N	-	f	Opportunità	f	4	2026-12-26 20:24:00.224405+00
336d5d39-57a4-493d-81c1-b866bde68ed5	#0EA5E9	2026-12-26 20:24:00.49575+00	file-text	t	t	quote	Preventivo	number	0	\N	-	t	Preventivi	f	5	2026-12-26 20:24:00.529267+00
51959719-d2c9-4a1e-b340-8122ff67e0cf	#6366F1	2026-12-26 20:24:01.327919+00	box	t	t	product	Prodotto/Servizio	\N	0	\N	-	f	Prodotti/Servizi	f	6	2026-12-26 20:24:01.327939+00
f52452a4-2976-4eab-9e6e-45927d97455a	#0891B2	2026-12-26 20:24:01.607531+00	file-signature	t	t	contract	Contratto	\N	0	\N	-	f	Contratti	f	7	2026-12-26 20:24:01.607564+00
de4750ab-3112-492a-8065-16a913b5635d	#14B8A6	2026-12-26 20:24:01.909894+00	folder-kanban	t	t	project	Progetto	\N	0	\N	-	f	Progetti	f	8	2026-12-26 20:24:01.909923+00
ac7f0d1e-db0c-40d5-b9e1-98070a3c1fa5	#84CC16	2026-12-26 20:24:02.140185+00	check-square	t	t	task	Attività	\N	0	\N	-	f	Attività	f	9	2026-12-26 20:24:02.140213+00
dee97017-62e1-48fe-99fe-1931c092cbaf	#EF4444	2026-12-26 20:24:02.340838+00	life-buoy	t	t	ticket	Ticket	number	0	TT	-	f	Ticket	f	10	2026-12-26 20:24:02.388382+00
e4c6ee99-fa1d-4983-871c-e972a98fc573	#64748B	2026-12-26 20:24:02.706835+00	file	t	t	document	Documento	\N	0	\N	-	f	Documenti	f	11	2026-12-26 20:24:02.706852+00
f78144c0-07e9-4be7-bee3-6fcebb954626	#A855F7	2026-12-26 20:24:02.837592+00	image	t	t	digital_asset	Asset digitale	\N	0	\N	-	f	Asset digitali	f	12	2026-12-26 20:24:02.837609+00
fbbeed78-2227-4b13-997b-f0552d7b2479	#22D3EE	2026-12-26 20:24:03.008496+00	message-circle	t	t	communication	Comunicazione	\N	0	\N	-	f	Comunicazioni	f	13	2026-12-26 20:24:03.008515+00
61c37028-8441-48f8-9af5-6faf693e4d56	#3B82F6	2026-12-26 20:24:03.285858+00	calendar	t	t	calendar_event	Evento	\N	0	\N	-	f	Eventi	f	14	2026-12-26 20:24:03.285869+00
50fa5a11-0478-406d-a352-e2b5a526e447	#F97316	2026-12-26 20:24:03.501395+00	repeat	t	t	subscription	Abbonamento	\N	0	\N	-	f	Abbonamenti	f	15	2026-12-26 20:24:03.501416+00
e7b0b95c-d6da-485f-82d6-a738a06d5e32	#059669	2026-12-26 20:24:03.641991+00	receipt	t	t	invoice	Fattura	number	4	FT	-	t	Fatture	f	16	2026-12-26 20:24:03.697495+00
d8e5da50-e798-4916-ba27-99fa2c5ae4cf	#16A34A	2026-12-26 20:24:04.328471+00	credit-card	t	t	payment	Pagamento	\N	0	\N	-	f	Pagamenti	f	17	2026-12-26 20:24:04.328496+00
d9fd406b-f8e2-4521-b154-a073ee734352	#EAB308	2026-12-26 20:24:04.62059+00	bell	t	t	reminder	Promemoria	\N	0	\N	-	f	Reminder	f	18	2026-12-26 20:24:04.688067+00
767d4df6-7d7c-430c-9940-a055b0e19c9e	#78716C	2026-12-26 20:24:04.927749+00	truck	t	t	supplier	Fornitore	\N	0	\N	-	f	Fornitori	f	19	2026-12-26 20:24:04.927768+00
1f885e29-2a2a-4047-b4ff-da79440a2572	#0284C7	2026-12-26 20:24:05.202506+00	clipboard-list	t	t	sales_order	Ordine di vendita	\N	0	\N	-	f	Ordini di vendita	f	20	2026-12-26 20:24:05.202524+00
59fe5eda-379f-4be4-b2c6-ee7703aba2d1	#7C3AED	2026-12-26 20:24:05.593487+00	package-check	t	t	delivery_note	DDT	\N	0	\N	-	f	DDT	f	21	2026-12-26 20:24:05.593503+00
52bd7fef-3dda-4b84-a1a0-54f5ac188ee0	#D97706	2026-12-26 20:24:06.00816+00	map-pin	t	t	visit_report	Report visita	\N	0	\N	-	f	Report visite	f	22	2026-12-26 20:24:06.00818+00
4bb230bc-ed46-4b34-b5dc-84791f8655ff	#DC2626	2026-12-26 20:24:06.166428+00	percent	t	t	vat_rate	Aliquota IVA	\N	0	\N	-	f	Aliquote IVA	f	23	2026-12-26 20:24:06.166444+00
ea44165e-66d8-411c-866d-1750de318e77	#0F766E	2026-12-26 20:24:06.290859+00	wallet	t	t	payment_method	Modalità di pagamento	\N	0	\N	-	f	Modalità di pagamento	f	24	2026-12-26 20:24:06.290873+00
4ec7d550-1d11-4222-83dc-c46983666305	#4F46E5	2026-12-26 20:24:06.462174+00	list-ordered	t	t	price_book	Listino	\N	0	\N	-	f	Listini	f	25	2026-12-26 20:24:06.462192+00
a8360066-ccd1-4613-ab94-e19eae42fb56	#4338CA	2026-12-26 20:24:06.583037+00	tag	t	t	price_book_item	Riga di listino	\N	0	\N	-	f	Righe di listino	f	26	2026-12-26 20:24:06.583049+00
c04a5086-0692-4004-ba20-5dd1c7d18652	#0369A1	2026-12-26 20:24:06.763617+00	shield-check	t	t	service_contract	Contratto di servizio	\N	0	\N	-	f	Contratti di servizio	f	27	2026-12-26 20:24:06.763631+00
0d00fa61-a149-4f8c-89be-2e4b6816d0a7	#475569	2026-12-26 20:24:06.951655+00	cpu	t	t	asset	Asset	\N	0	\N	-	f	Asset	f	28	2026-12-26 20:24:06.951664+00
9dee46b3-0c87-4749-a28f-fd5beeb651ec	#0D9488	2026-12-26 20:24:07.069189+00	list-checks	t	t	project_task	Compito di progetto	\N	0	\N	-	f	Compiti di progetto	f	29	2026-12-26 20:24:07.069201+00
996adb0e-ff1e-4ad2-9ba3-d882b57de6bd	#059669	2026-12-26 20:24:07.188133+00	layout-template	t	t	project_template	Template progettuale	\N	0	\N	-	f	Templates progettuali	f	30	2026-12-26 20:24:07.188147+00
3167ec64-0165-4032-9a17-a1bf1d073189	#CA8A04	2026-12-26 20:24:07.260236+00	timer	t	t	time_entry	Time tracker	\N	0	\N	-	f	Time tracker	f	31	2026-12-26 20:24:07.260245+00
17dc4e08-8c9f-45bb-9b97-a0aa7438bfce	#DB2777	2026-12-26 20:24:07.368146+00	users	t	t	marketing_list	Lista marketing	\N	0	\N	-	f	Liste marketing	f	32	2026-12-26 20:24:07.368157+00
b16375d5-1375-4007-a360-c9f35f8429e7	#BE185D	2026-12-26 20:24:07.448744+00	mail	t	t	email_template	Modello email	\N	0	\N	-	f	Modelli email	f	33	2026-12-26 20:24:07.448755+00
e1ba28fc-0bbc-46b7-befe-e172100da183	#E11D48	2026-12-26 20:24:07.54182+00	megaphone	t	t	campaign	Campagna	\N	0	\N	-	f	Campagne	f	34	2026-12-26 20:24:07.541841+00
230e1fcc-7035-4bba-ba9a-fc84631cf6fb	#9333EA	2026-12-26 20:24:07.658789+00	flag	t	t	goal	Obiettivo	\N	0	\N	-	f	Obiettivi	f	35	2026-12-26 20:24:07.658816+00
\.

COPY public.page (id, created_at, is_generated, is_system, key, label, layout, type, updated_at, object_type_id) FROM stdin;
4009e51e-aa44-4470-9afc-08e001921839	2026-12-26 20:23:58.907396+00	t	t	company:list	Aziende	{"columns": ["name", "vat", "website", "email", "phone"]}	LIST	2026-12-26 20:23:58.907448+00	ab974e38-61b6-4246-8630-c02bbc7d73d2
f8b4c90b-6af4-42b1-9b55-fcfbb9b630f5	2026-12-26 20:23:58.926073+00	t	t	company:detail	Azienda	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:23:58.926109+00	ab974e38-61b6-4246-8630-c02bbc7d73d2
7eb3f082-cc37-4ccc-9b5d-75516044c37d	2026-12-26 20:23:59.728849+00	t	t	contact:list	Contatti	{"columns": ["firstName", "lastName", "email", "phone", "role"]}	LIST	2026-12-26 20:23:59.72889+00	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
84372023-6e3c-450d-ad4d-f3b1f447acd5	2026-12-26 20:23:59.799954+00	t	t	contact:detail	Contatto	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:23:59.799989+00	0a3fe46a-f31d-4cc9-a2a2-017de6613ffa
ed385b81-cd2b-4c1c-a37c-d848f9e57e18	2026-12-26 20:23:59.987626+00	t	t	lead:list	Lead	{"columns": ["name", "email", "source", "status"]}	LIST	2026-12-26 20:23:59.987646+00	b1d31270-c0a4-48e7-91ea-cf16a894252b
1a498d33-1c23-4487-9a8b-e68666301d0b	2026-12-26 20:23:59.99659+00	t	t	lead:detail	Lead	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:23:59.996613+00	b1d31270-c0a4-48e7-91ea-cf16a894252b
f16f2023-2824-4a7d-ad83-3a949cecc39c	2026-12-26 20:24:00.138899+00	t	t	pipeline:list	Pipeline	{"columns": ["name", "stages"]}	LIST	2026-12-26 20:24:00.138932+00	a5af914c-869a-46b5-8ad5-d179562bed9b
7f0c9125-6211-4e7f-908d-a8e607cc81c4	2026-12-26 20:24:00.186735+00	t	t	pipeline:detail	Pipeline	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:00.186754+00	a5af914c-869a-46b5-8ad5-d179562bed9b
c2bc6b5c-9fa3-40eb-991b-ae061b9d7401	2026-12-26 20:24:00.419097+00	t	t	opportunity:list	Opportunità	{"columns": ["name", "amount", "stage", "closeDate"]}	LIST	2026-12-26 20:24:00.419119+00	46f5d0f1-5266-45a7-bec8-24f94d4bf99a
4f7899b8-b5ac-4566-9112-0481b37c0a52	2026-12-26 20:24:00.42995+00	t	t	opportunity:detail	Opportunità	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:00.429972+00	46f5d0f1-5266-45a7-bec8-24f94d4bf99a
fdf78f50-26f8-4608-8750-1d5a198f7de7	2026-12-26 20:24:01.233253+00	t	t	quote:list	Preventivi	{"columns": ["number", "total", "status", "validUntil", "subject"]}	LIST	2026-12-26 20:24:01.233319+00	336d5d39-57a4-493d-81c1-b866bde68ed5
9aad7e85-cd7e-4273-98f6-67ead08e84be	2026-12-26 20:24:01.288899+00	t	t	quote:detail	Preventivo	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:01.288917+00	336d5d39-57a4-493d-81c1-b866bde68ed5
99f44b90-2e30-4aa5-b690-510d98cc06a6	2026-12-26 20:24:01.513209+00	t	t	product:list	Prodotti/Servizi	{"columns": ["name", "sku", "price", "kind"]}	LIST	2026-12-26 20:24:01.513247+00	51959719-d2c9-4a1e-b340-8122ff67e0cf
6e774989-df48-47c5-846a-06c1e6f25045	2026-12-26 20:24:01.588162+00	t	t	product:detail	Prodotto/Servizio	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:01.588189+00	51959719-d2c9-4a1e-b340-8122ff67e0cf
1d9906e4-ec82-4d26-87b5-5c351baf7831	2026-12-26 20:24:01.821006+00	t	t	contract:list	Contratti	{"columns": ["title", "value", "startDate", "endDate", "status"]}	LIST	2026-12-26 20:24:01.821065+00	f52452a4-2976-4eab-9e6e-45927d97455a
1b416378-5f45-41d1-9824-865b2d81a63f	2026-12-26 20:24:01.830956+00	t	t	contract:detail	Contratto	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:01.830972+00	f52452a4-2976-4eab-9e6e-45927d97455a
805e40bd-2583-49bc-9b21-73780e7ea8c3	2026-12-26 20:24:02.092606+00	t	t	project:list	Progetti	{"columns": ["name", "status", "budget", "deadline"]}	LIST	2026-12-26 20:24:02.09263+00	de4750ab-3112-492a-8065-16a913b5635d
ab2b4ac3-23d4-4a5d-b8b0-4c8a12a84c5a	2026-12-26 20:24:02.100927+00	t	t	project:detail	Progetto	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:02.100951+00	de4750ab-3112-492a-8065-16a913b5635d
b0714d3d-38a9-4564-93c0-cedeb1112549	2026-12-26 20:24:02.309262+00	t	t	task:list	Attività	{"columns": ["title", "status", "priority", "dueDate", "assignee"]}	LIST	2026-12-26 20:24:02.309289+00	ac7f0d1e-db0c-40d5-b9e1-98070a3c1fa5
c761e6c8-1ae7-4269-901d-7d9f7d0e5c6a	2026-12-26 20:24:02.320062+00	t	t	task:detail	Attività	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:02.320084+00	ac7f0d1e-db0c-40d5-b9e1-98070a3c1fa5
ba288828-001a-49e7-8a47-f98d8b05861a	2026-12-26 20:24:02.63655+00	t	t	ticket:list	Ticket	{"columns": ["subject", "number", "description", "status", "priority"]}	LIST	2026-12-26 20:24:02.636571+00	dee97017-62e1-48fe-99fe-1931c092cbaf
d8ce926c-5fb5-4b9f-8ac1-17fe0bada27c	2026-12-26 20:24:02.687778+00	t	t	ticket:detail	Ticket	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:02.687819+00	dee97017-62e1-48fe-99fe-1931c092cbaf
3dcb0c35-6c20-4e8f-8440-8fa7ceba28d5	2026-12-26 20:24:02.808437+00	t	t	document:list	Documenti	{"columns": ["name", "file", "category"]}	LIST	2026-12-26 20:24:02.808465+00	e4c6ee99-fa1d-4983-871c-e972a98fc573
0f3dbdab-1a32-47f9-9e6b-3b9c1ae0e5b0	2026-12-26 20:24:02.816287+00	t	t	document:detail	Documento	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:02.816302+00	e4c6ee99-fa1d-4983-871c-e972a98fc573
5fa1aed8-f1e0-4642-b8e8-105ee8f3de6f	2026-12-26 20:24:02.936946+00	t	t	digital_asset:list	Asset digitali	{"columns": ["name", "file", "tags"]}	LIST	2026-12-26 20:24:02.936969+00	f78144c0-07e9-4be7-bee3-6fcebb954626
81bca224-3bbd-4b80-8ece-f3a6253af15c	2026-12-26 20:24:02.986023+00	t	t	digital_asset:detail	Asset digitale	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:02.986046+00	f78144c0-07e9-4be7-bee3-6fcebb954626
5daf2004-7b7c-40c8-b79e-d231a275db37	2026-12-26 20:24:03.185994+00	t	t	communication:list	Comunicazioni	{"columns": ["subject", "channel", "body", "date"]}	LIST	2026-12-26 20:24:03.186084+00	fbbeed78-2227-4b13-997b-f0552d7b2479
10bfc067-d742-403e-8fca-554d882e6553	2026-12-26 20:24:03.205161+00	t	t	communication:detail	Comunicazione	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:03.205195+00	fbbeed78-2227-4b13-997b-f0552d7b2479
cf2f5e88-7e4a-471e-8a5b-9dd7441fe7af	2026-12-26 20:24:03.433162+00	t	t	calendar_event:list	Eventi	{"columns": ["title", "start", "end", "location", "externalId"]}	LIST	2026-12-26 20:24:03.433187+00	61c37028-8441-48f8-9af5-6faf693e4d56
4f904d4c-6bf4-449d-8814-d39ece933e7c	2026-12-26 20:24:03.441418+00	t	t	calendar_event:detail	Evento	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:03.44144+00	61c37028-8441-48f8-9af5-6faf693e4d56
e5cec41a-effc-4b6c-b258-0e09b8be1dc6	2026-12-26 20:24:03.617376+00	t	t	subscription:list	Abbonamenti	{"columns": ["name", "amount", "interval", "renewalDate", "status"]}	LIST	2026-12-26 20:24:03.617396+00	50fa5a11-0478-406d-a352-e2b5a526e447
b506237d-d697-4bd4-88bb-b2a985a48690	2026-12-26 20:24:03.625598+00	t	t	subscription:detail	Abbonamento	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:03.625636+00	50fa5a11-0478-406d-a352-e2b5a526e447
4b49b01d-666a-4009-9e2b-65f6941afe00	2026-12-26 20:24:04.29334+00	t	t	invoice:list	Fatture	{"columns": ["number", "amount", "status", "issueDate", "dueDate"]}	LIST	2026-12-26 20:24:04.293362+00	e7b0b95c-d6da-485f-82d6-a738a06d5e32
3e91c849-47ae-45cb-ac65-d7a376727fc7	2026-12-26 20:24:04.303327+00	t	t	invoice:detail	Fattura	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:04.303353+00	e7b0b95c-d6da-485f-82d6-a738a06d5e32
6739bc4e-28ee-4f6f-acfb-5cfd866d272b	2026-12-26 20:24:04.502957+00	t	t	payment:list	Pagamenti	{"columns": ["amount", "method", "date"]}	LIST	2026-12-26 20:24:04.502978+00	d8e5da50-e798-4916-ba27-99fa2c5ae4cf
75fa99f3-a973-44da-895d-7c1be9052454	2026-12-26 20:24:04.513923+00	t	t	payment:detail	Pagamento	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:04.513947+00	d8e5da50-e798-4916-ba27-99fa2c5ae4cf
c50a94ff-9cc0-4c86-8a74-f11b46e6dc2d	2026-12-26 20:24:04.886662+00	t	t	reminder:list	Reminder	{"columns": ["title", "dueAt", "done"]}	LIST	2026-12-26 20:24:04.886678+00	d9fd406b-f8e2-4521-b154-a073ee734352
eed8b8f7-f159-4615-9267-65947f325ead	2026-12-26 20:24:04.904237+00	t	t	reminder:detail	Promemoria	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:04.904272+00	d9fd406b-f8e2-4521-b154-a073ee734352
44d8cc4b-d96d-4e26-bd9e-418755fcd02e	2026-12-26 20:24:05.149858+00	t	t	supplier:list	Fornitori	{"columns": ["name", "vat", "email", "phone", "website"]}	LIST	2026-12-26 20:24:05.149882+00	767d4df6-7d7c-430c-9940-a055b0e19c9e
626d6aa0-3969-4bb4-aa8a-6d032b06a868	2026-12-26 20:24:05.186164+00	t	t	supplier:detail	Fornitore	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:05.186178+00	767d4df6-7d7c-430c-9940-a055b0e19c9e
49bdd03b-44aa-451a-87ce-3ec00d5759cd	2026-12-26 20:24:05.516233+00	t	t	sales_order:list	Ordini di vendita	{"columns": ["subject", "number", "company", "contact", "quote"]}	LIST	2026-12-26 20:24:05.516259+00	1f885e29-2a2a-4047-b4ff-da79440a2572
4c596a33-c52c-42f3-8c55-afa670f81ce3	2026-12-26 20:24:05.523459+00	t	t	sales_order:detail	Ordine di vendita	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:05.523479+00	1f885e29-2a2a-4047-b4ff-da79440a2572
645aa1d9-0040-47ee-9296-69a6cfba3609	2026-12-26 20:24:05.935672+00	t	t	delivery_note:list	DDT	{"columns": ["subject", "number", "company", "salesOrder", "date"]}	LIST	2026-12-26 20:24:05.93569+00	59fe5eda-379f-4be4-b2c6-ee7703aba2d1
d680e382-9780-45a9-8714-7a9cdc2e7145	2026-12-26 20:24:05.987875+00	t	t	delivery_note:detail	DDT	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:05.987893+00	59fe5eda-379f-4be4-b2c6-ee7703aba2d1
4164c7d4-dccd-405d-9607-5c68016e97fd	2026-12-26 20:24:06.117644+00	t	t	visit_report:list	Report visite	{"columns": ["subject", "company", "contact", "date", "outcome"]}	LIST	2026-12-26 20:24:06.117664+00	52bd7fef-3dda-4b84-a1a0-54f5ac188ee0
5635c99d-d420-4672-97b1-40000578ddd1	2026-12-26 20:24:06.15118+00	t	t	visit_report:detail	Report visita	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:06.151203+00	52bd7fef-3dda-4b84-a1a0-54f5ac188ee0
1a01db9d-1289-4f30-9710-76b8c59cce25	2026-12-26 20:24:06.266572+00	t	t	vat_rate:list	Aliquote IVA	{"columns": ["name", "rate", "sdiNature", "isDefault"]}	LIST	2026-12-26 20:24:06.266589+00	4bb230bc-ed46-4b34-b5dc-84791f8655ff
a2b8affe-6792-4578-a907-a884850115fa	2026-12-26 20:24:06.272051+00	t	t	vat_rate:detail	Aliquota IVA	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:06.272067+00	4bb230bc-ed46-4b34-b5dc-84791f8655ff
943135b4-548a-4d8a-96fc-307831c1f754	2026-12-26 20:24:06.387747+00	t	t	payment_method:list	Modalità di pagamento	{"columns": ["name", "days", "sdiCode", "notes"]}	LIST	2026-12-26 20:24:06.387767+00	ea44165e-66d8-411c-866d-1750de318e77
38714811-3311-494b-9c6d-5a6329389bb5	2026-12-26 20:24:06.44879+00	t	t	payment_method:detail	Modalità di pagamento	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:06.448802+00	ea44165e-66d8-411c-866d-1750de318e77
39f724c7-c48b-4a86-85c7-66838f760cd4	2026-12-26 20:24:06.562518+00	t	t	price_book:list	Listini	{"columns": ["name", "currency", "validFrom", "validTo", "isDefault"]}	LIST	2026-12-26 20:24:06.562534+00	4ec7d550-1d11-4222-83dc-c46983666305
3807f2ec-16d1-4721-a28b-26ab3a4b48be	2026-12-26 20:24:06.568645+00	t	t	price_book:detail	Listino	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:06.568657+00	4ec7d550-1d11-4222-83dc-c46983666305
7e2c12fe-e481-4d26-8cf9-df4185f41195	2026-12-26 20:24:06.688833+00	t	t	price_book_item:list	Righe di listino	{"columns": ["priceBook", "product", "price", "minQuantity"]}	LIST	2026-12-26 20:24:06.688845+00	a8360066-ccd1-4613-ab94-e19eae42fb56
1a055787-c865-4f99-9d63-9f84f27bfa81	2026-12-26 20:24:06.751875+00	t	t	price_book_item:detail	Riga di listino	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:06.751895+00	a8360066-ccd1-4613-ab94-e19eae42fb56
f7f9e4b6-07ac-4d64-a029-13201b443021	2026-12-26 20:24:06.899493+00	t	t	service_contract:list	Contratti di servizio	{"columns": ["subject", "company", "startDate", "endDate", "status"]}	LIST	2026-12-26 20:24:06.899522+00	c04a5086-0692-4004-ba20-5dd1c7d18652
f1ca8a95-42f9-43f8-9b5e-a68c59cd19bb	2026-12-26 20:24:06.902958+00	t	t	service_contract:detail	Contratto di servizio	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:06.902967+00	c04a5086-0692-4004-ba20-5dd1c7d18652
82876f2f-3b4e-4eb3-a89e-a717efcc6b6f	2026-12-26 20:24:07.04906+00	t	t	asset:list	Asset	{"columns": ["name", "company", "product", "serial", "installedAt"]}	LIST	2026-12-26 20:24:07.049071+00	0d00fa61-a149-4f8c-89be-2e4b6816d0a7
6acce90a-031e-4cf5-894b-bdf8bf19ebe2	2026-12-26 20:24:07.054434+00	t	t	asset:detail	Asset	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:07.054447+00	0d00fa61-a149-4f8c-89be-2e4b6816d0a7
67ee7473-a58c-461d-a216-b8375d403f86	2026-12-26 20:24:07.159906+00	t	t	project_task:list	Compiti di progetto	{"columns": ["title", "project", "status", "assignee", "startDate"]}	LIST	2026-12-26 20:24:07.159921+00	9dee46b3-0c87-4749-a28f-fd5beeb651ec
33e2968d-4d34-452a-b7df-0a6d7546239c	2026-12-26 20:24:07.165632+00	t	t	project_task:detail	Compito di progetto	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:07.165644+00	9dee46b3-0c87-4749-a28f-fd5beeb651ec
76839dec-364c-4224-b82f-c9b624048445	2026-12-26 20:24:07.240362+00	t	t	project_template:list	Templates progettuali	{"columns": ["name", "description", "tasks"]}	LIST	2026-12-26 20:24:07.240376+00	996adb0e-ff1e-4ad2-9ba3-d882b57de6bd
44c9c150-a55e-4349-961c-24ed956e2bba	2026-12-26 20:24:07.246846+00	t	t	project_template:detail	Template progettuale	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:07.24686+00	996adb0e-ff1e-4ad2-9ba3-d882b57de6bd
a8f60e6a-4b28-4da4-a65f-819a750eddad	2026-12-26 20:24:07.348033+00	t	t	time_entry:list	Time tracker	{"columns": ["description", "user", "date", "hours", "billable"]}	LIST	2026-12-26 20:24:07.348047+00	3167ec64-0165-4032-9a17-a1bf1d073189
d2878021-bf03-4310-b1b0-c766f3c5141e	2026-12-26 20:24:07.352885+00	t	t	time_entry:detail	Time tracker	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:07.353599+00	3167ec64-0165-4032-9a17-a1bf1d073189
6bc2b779-ba7e-4732-a965-d2975860bf5f	2026-12-26 20:24:07.428981+00	t	t	marketing_list:list	Liste marketing	{"columns": ["name", "description", "kind", "filter"]}	LIST	2026-12-26 20:24:07.428994+00	17dc4e08-8c9f-45bb-9b97-a0aa7438bfce
fcb67988-d7fa-44d5-a581-7c429f00f2fd	2026-12-26 20:24:07.434066+00	t	t	marketing_list:detail	Lista marketing	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:07.434078+00	17dc4e08-8c9f-45bb-9b97-a0aa7438bfce
12833d87-c352-4331-9c26-84d0bffdb737	2026-12-26 20:24:07.520643+00	t	t	email_template:list	Modelli email	{"columns": ["name", "subject", "body", "objectKey"]}	LIST	2026-12-26 20:24:07.520654+00	b16375d5-1375-4007-a360-c9f35f8429e7
a36c8add-9cc2-45ae-8471-008e7f743015	2026-12-26 20:24:07.527151+00	t	t	email_template:detail	Modello email	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:07.527177+00	b16375d5-1375-4007-a360-c9f35f8429e7
c2d41226-014d-4882-970b-0d7cd654f45a	2026-12-26 20:24:07.637976+00	t	t	campaign:list	Campagne	{"columns": ["name", "channel", "status", "list", "template"]}	LIST	2026-12-26 20:24:07.637992+00	e1ba28fc-0bbc-46b7-befe-e172100da183
02c5510a-8a9b-4dc9-af3f-98bfe3128af5	2026-12-26 20:24:07.646747+00	t	t	campaign:detail	Campagna	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:07.646763+00	e1ba28fc-0bbc-46b7-befe-e172100da183
6bce33d2-6037-4240-9fc3-e14888eff77d	2026-12-26 20:24:07.739085+00	t	t	goal:list	Obiettivi	{"columns": ["name", "owner", "metric", "target", "current"]}	LIST	2026-12-26 20:24:07.739098+00	230e1fcc-7035-4bba-ba9a-fc84631cf6fb
3ef15682-6280-4a11-b184-f47ecd45ee10	2026-12-26 20:24:07.743722+00	t	t	goal:detail	Obiettivo	{"sections": ["fields", "relations", "timeline"]}	DETAIL	2026-12-26 20:24:07.743734+00	230e1fcc-7035-4bba-ba9a-fc84631cf6fb
\.

COPY public.pdf_template (id, created_at, html, is_system, key, label, margin_mm, object_key, page_size, updated_at) FROM stdin;
bb3c77e3-c0f2-457c-94b1-9929bac03f9b	2026-12-26 20:24:09.432522+00	<html></html>	t	sales_order-default	Ordine standard	15	sales_order	A4	2026-12-26 20:24:09.432529+00
5dc207bd-cc9e-432b-a843-9ee6b10cf3d9	2026-12-26 20:24:09.447209+00	<html></html>	t	invoice-default	Fattura standard	15	invoice	A4	2026-12-26 20:24:09.447216+00
5b454226-151b-454f-b705-0e405a94045c	2026-12-26 20:24:09.487058+00	<html></html>	t	delivery_note-default	DDT standard	15	delivery_note	A4	2026-12-26 20:24:09.487065+00
1969d617-dba2-455d-8441-89cd4899f630	2026-12-26 20:24:09.498852+00	<html></html>	t	quote-default	Preventivo standard	15	quote	A4	2026-12-26 20:24:09.498865+00
\.

COPY public.record (id, created_at, data, is_deleted, owner_id, status, title, updated_at, object_type_id) FROM stdin;
f78575a9-cc45-4e18-9362-59bb75dde29a	2026-12-26 20:24:09.205549+00	{"name": "IVA 22%", "rate": 22, "isDefault": true}	f	\N	\N	IVA 22%	2026-12-26 20:24:09.205561+00	4bb230bc-ed46-4b34-b5dc-84791f8655ff
da759f2f-8732-4160-8a3d-63705b5d9c06	2026-12-26 20:24:09.218775+00	{"name": "IVA 10%", "rate": 10, "isDefault": false}	f	\N	\N	IVA 10%	2026-12-26 20:24:09.218782+00	4bb230bc-ed46-4b34-b5dc-84791f8655ff
fe94e8a1-91d1-4a79-a165-3fe2a41ddd3a	2026-12-26 20:24:09.235528+00	{"name": "IVA 5%", "rate": 5, "isDefault": false}	f	\N	\N	IVA 5%	2026-12-26 20:24:09.235543+00	4bb230bc-ed46-4b34-b5dc-84791f8655ff
1d792a47-c765-4be2-8b86-b3e38b5fc328	2026-12-26 20:24:09.287297+00	{"name": "IVA 4%", "rate": 4, "isDefault": false}	f	\N	\N	IVA 4%	2026-12-26 20:24:09.287305+00	4bb230bc-ed46-4b34-b5dc-84791f8655ff
275680ac-5eab-4c0c-af31-d77201ef72e3	2026-12-26 20:24:09.297489+00	{"name": "Esente art. 10", "rate": 0, "isDefault": false, "sdiNature": "N4"}	f	\N	\N	Esente art. 10	2026-12-26 20:24:09.297498+00	4bb230bc-ed46-4b34-b5dc-84791f8655ff
53886476-7454-41a2-8e5f-f6e0757619a9	2026-12-26 20:24:09.307152+00	{"name": "Non imponibile art. 8", "rate": 0, "isDefault": false, "sdiNature": "N3.1"}	f	\N	\N	Non imponibile art. 8	2026-12-26 20:24:09.307165+00	4bb230bc-ed46-4b34-b5dc-84791f8655ff
fb0cba99-2e43-4162-ad19-1abf41d7428b	2026-12-26 20:24:09.317794+00	{"name": "Reverse charge", "rate": 0, "isDefault": false, "sdiNature": "N6.9"}	f	\N	\N	Reverse charge	2026-12-26 20:24:09.3178+00	4bb230bc-ed46-4b34-b5dc-84791f8655ff
5335d15a-2006-4b90-9e66-bce207aa0eb4	2026-12-26 20:24:09.330772+00	{"days": 0, "name": "Rimessa diretta", "sdiCode": "MP01"}	f	\N	\N	Rimessa diretta	2026-12-26 20:24:09.330779+00	ea44165e-66d8-411c-866d-1750de318e77
0d35e7b7-38b7-4c29-bdb1-17194024ae5e	2026-12-26 20:24:09.340247+00	{"days": 30, "name": "Bonifico 30 gg", "sdiCode": "MP05"}	f	\N	\N	Bonifico 30 gg	2026-12-26 20:24:09.340255+00	ea44165e-66d8-411c-866d-1750de318e77
fa3e68bd-c3bc-40ac-9c7d-79846b81484d	2026-12-26 20:24:09.385817+00	{"days": 60, "name": "Bonifico 60 gg", "sdiCode": "MP05"}	f	\N	\N	Bonifico 60 gg	2026-12-26 20:24:09.385822+00	ea44165e-66d8-411c-866d-1750de318e77
ce5e401e-288f-415a-b972-51cfcb3743cc	2026-12-26 20:24:09.398895+00	{"days": 30, "name": "Bonifico 30 gg fine mese", "sdiCode": "MP05"}	f	\N	\N	Bonifico 30 gg fine mese	2026-12-26 20:24:09.398903+00	ea44165e-66d8-411c-866d-1750de318e77
93661dfd-4656-4089-a7ff-21fe6442f96b	2026-12-26 20:24:09.408376+00	{"days": 60, "name": "RiBa 60 gg", "sdiCode": "MP12"}	f	\N	\N	RiBa 60 gg	2026-12-26 20:24:09.408383+00	ea44165e-66d8-411c-866d-1750de318e77
bb71606a-e514-40f3-8cde-254f93cb579d	2026-12-26 20:24:09.416774+00	{"days": 0, "name": "Carta di credito", "sdiCode": "MP08"}	f	\N	\N	Carta di credito	2026-12-26 20:24:09.416779+00	ea44165e-66d8-411c-866d-1750de318e77
\.

COPY public.report (id, folder, object_key, owner_id, query, render, title) FROM stdin;
19c03c14-16ff-45c5-8e35-d1503e0fc7b1	Supporto	ticket	\N	{"rows": [{"field": "createdAt", "grain": "MONTH"}], "filter": {"combinator": "and", "conditions": [{"op": "eq", "field": "status", "value": "open"}]}, "metrics": [{"field": null, "label": "Numero", "aggregate": "COUNT", "secondField": null}], "objectKey": "ticket", "orderDesc": false}	BAR	TICKET - Aperti per mese (ultimi 12 mesi)
48894790-52ab-49c2-94ee-865d5bb09372	Supporto	ticket	\N	{"rows": [{"field": "assignee", "grain": "NONE"}], "filter": {"combinator": "and", "conditions": [{"op": "ne", "field": "status", "value": "closed"}]}, "metrics": [{"field": null, "label": "Numero", "aggregate": "COUNT", "secondField": null}], "orderBy": "met0", "objectKey": "ticket", "orderDesc": true}	GRID	TICKET - Non chiusi per assegnatario
1cc8540b-894b-4163-babf-19971c875565	Supporto	ticket	\N	{"rows": [{"field": "createdAt", "grain": "MONTH"}], "metrics": [{"field": "createdAt", "label": "Giorni", "aggregate": "AVG_DAYS_BETWEEN", "secondField": "closedAt"}], "objectKey": "ticket", "orderDesc": false}	LINE	TICKET - Giorni medi per chiusura (ultimi 12 mesi)
f074609b-c28f-439b-9325-90cdd9c6303c	Vendite	opportunity	\N	{"rows": [{"field": "stage", "grain": "NONE"}], "metrics": [{"field": null, "label": "Numero", "aggregate": "COUNT", "secondField": null}, {"field": "amount", "label": "Importo", "aggregate": "SUM", "secondField": null}], "objectKey": "opportunity", "orderDesc": false}	BAR	OPPORTUNITA' - Numero e valore per stadio
211afe46-f5fd-484e-9610-8be5e1f4a403	Vendite	opportunity	\N	{"rows": [{"field": "stage", "grain": "NONE"}], "columns": [{"field": "closeDate", "grain": "MONTH"}], "metrics": [{"field": null, "label": "Numero", "aggregate": "COUNT", "secondField": null}, {"field": "amount", "label": "Importo", "aggregate": "SUM", "secondField": null}], "objectKey": "opportunity", "orderDesc": false}	GRID	OPPORTUNITA' - Stadio per mese di chiusura attesa
e3a88d80-1387-4a64-8430-b461cb317d2e	Vendite	lead	\N	{"rows": [{"field": "source", "grain": "NONE"}], "metrics": [{"field": null, "label": "Numero", "aggregate": "COUNT", "secondField": null}], "orderBy": "met0", "objectKey": "lead", "orderDesc": true}	PIE	LEAD - Per fonte
\.

COPY public.role (id, created_at, is_system, key, label) FROM stdin;
93d6339d-5b87-445c-8f14-e03d1fe755d0	2026-12-26 20:23:57.392704+00	t	agent	Agent
2ba319b1-a62e-411c-9447-f2cea49b2e49	2026-12-26 20:23:57.442832+00	t	owner	Owner
6418f0d4-5ef0-4dbc-b410-d2bd874ccefd	2026-12-26 20:23:57.448433+00	t	admin	Admin
6ba56218-b10f-4dc7-ad2c-96c2b2d9ac4a	2026-12-26 20:23:57.488176+00	t	member	Member
aebeabeb-ffdd-464b-8302-551588c56246	2026-12-26 20:23:57.495937+00	t	manager	Manager
951c1b2e-d48f-4101-9716-e2d0ff66c624	2026-12-26 20:23:57.503297+00	t	viewer	Viewer
\.

COPY public.user_preference (user_id, currency, currency_decimals, date_format, decimal_separator, group_separator, symbol_placement, truncate_trailing_zeros, updated_at) FROM stdin;
\.

COPY public.workflow (id, actions, conditions, created_at, description, graph, is_active, name, trigger, updated_at) FROM stdin;
4a44692d-1b89-438a-8219-3ac5aad8a60e	[{"map": {"name": "Opp. da {{record.name}}", "stage": "prospect"}, "type": "create_record", "objectKey": "opportunity"}, {"type": "notify_user", "title": "Nuova opportunità dal lead {{record.name}}", "target": "owner"}]	{"all": [{"op": "eq", "field": "status", "value": "qualified"}]}	2026-12-26 20:24:09.008727+00	Quando un lead diventa qualificato, genera un'opportunità e avvisa il responsabile.	\N	t	Lead qualificato → crea Opportunità	{"type": "field.changed", "field": "status", "objectKey": "lead"}	2026-12-26 20:24:09.008735+00
60bc8120-69fe-4ccf-b74e-68f239ecb281	[{"map": {"name": "Progetto {{record.name}}", "budget": "{{record.amount}}", "status": "planned"}, "type": "create_record", "objectKey": "project"}, {"map": {"amount": "{{record.amount}}", "number": "FT-{{record.name}}", "status": "draft"}, "type": "create_record", "objectKey": "invoice"}, {"type": "notify_user", "title": "Opportunità vinta: {{record.name}} 🎉", "target": "owner"}]	{"all": [{"op": "eq", "field": "stage", "value": "won"}]}	2026-12-26 20:24:09.021264+00	Quando un'opportunità è vinta, apre il progetto e prepara la fattura.	\N	t	Opportunità vinta → Progetto + Fattura	{"type": "field.changed", "field": "stage", "objectKey": "opportunity"}	2026-12-26 20:24:09.021274+00
791ea2d1-c2ac-47fa-8ff8-e8527d8e7cac	[{"type": "create_reminder", "title": "Scadenza progetto {{record.name}}", "dueField": "deadline", "_objectKey": "project", "offsetDays": 3}]	{"all": [{"op": "is_set", "field": "deadline"}]}	2026-12-26 20:24:09.043005+00	Programma un promemoria 3 giorni prima della scadenza del progetto (visibile a calendario).	\N	t	Progetto creato → reminder scadenza	{"type": "record.created", "objectKey": "project"}	2026-12-26 20:24:09.043032+00
ed08144c-4d42-420f-ba91-11d734e79224	[{"type": "create_reminder", "title": "Attività: {{record.title}}", "dueField": "dueDate", "_objectKey": "task"}, {"type": "create_calendar_event", "title": "{{record.title}}", "startField": "dueDate"}]	{"all": [{"op": "is_set", "field": "dueDate"}]}	2026-12-26 20:24:09.054507+00	Ogni attività con scadenza crea un promemoria e un evento in calendario.	\N	t	Attività con scadenza → reminder + evento	{"type": "record.created", "objectKey": "task"}	2026-12-26 20:24:09.054514+00
eae5e18f-e4b7-4177-a1e7-32675be082ff	[{"type": "notify_user", "title": "Ticket URGENTE: {{record.subject}}", "target": "owner"}, {"type": "create_reminder", "title": "Escalation ticket {{record.subject}}", "_objectKey": "ticket", "delayHours": 4}]	{"all": [{"op": "eq", "field": "priority", "value": "urgent"}]}	2026-12-26 20:24:09.085443+00	Notifica immediata e promemoria di escalation a 4 ore per i ticket urgenti.	\N	t	Ticket urgente → escalation	{"type": "record.created", "objectKey": "ticket"}	2026-12-26 20:24:09.085451+00
688d2a6b-0966-4a6d-a7bc-cd8127996f4b	[{"set": {"status": "overdue"}, "type": "update_record"}, {"type": "notify_user", "title": "Fattura scaduta: {{record.number}}", "target": "owner"}]	{"all": [{"op": "neq", "field": "status", "value": "paid"}, {"op": "lt", "field": "dueDate", "value": "today"}]}	2026-12-26 20:24:09.096438+00	Ogni mattina marca come scadute le fatture non pagate oltre la data e avvisa.	\N	t	Fatture scadute (giornaliero)	{"cron": "0 6 * * *", "type": "schedule", "objectKey": "invoice"}	2026-12-26 20:24:09.096446+00
9e58d0fb-1c57-4036-906d-8d1ec591932d	[{"type": "create_reminder", "title": "Rinnovo {{record.name}}", "dueField": "renewalDate", "_objectKey": "subscription"}]	{"all": [{"op": "in_days", "field": "renewalDate", "value": 7}]}	2026-12-26 20:24:09.104909+00	Promemoria automatico una settimana prima del rinnovo abbonamento.	\N	t	Rinnovo abbonamento tra 7 giorni	{"cron": "0 7 * * *", "type": "schedule", "objectKey": "subscription"}	2026-12-26 20:24:09.104915+00
9e8dbe29-df99-4d42-9215-09e8e76441d9	[{"type": "create_reminder", "title": "Rinnovo contratto {{record.title}}", "dueField": "endDate", "_objectKey": "contract", "offsetDays": 7}]	{"all": [{"op": "in_days", "field": "endDate", "value": 30}]}	2026-12-26 20:24:09.116989+00	Promemoria di rinnovo 30 giorni prima della fine del contratto.	\N	t	Contratto in scadenza (30 giorni)	{"cron": "0 7 * * *", "type": "schedule", "objectKey": "contract"}	2026-12-26 20:24:09.116996+00
2465e804-5cd8-4269-b85c-81922156d96a	[{"map": {"title": "Contratto {{record.number}}", "value": "{{record.total}}", "status": "active"}, "type": "create_record", "objectKey": "contract"}]	{"all": [{"op": "eq", "field": "status", "value": "accepted"}]}	2026-12-26 20:24:09.126814+00	Quando un preventivo è accettato, genera la bozza di contratto.	\N	t	Preventivo accettato → Contratto	{"type": "field.changed", "field": "status", "objectKey": "quote"}	2026-12-26 20:24:09.126823+00
82fc2c49-e42a-4345-ac4b-6c57fda92560	[{"type": "create_task", "title": "Analisi perdita: {{record.name}}", "delayHours": 48}]	{"all": [{"op": "eq", "field": "stage", "value": "lost"}]}	2026-12-26 20:24:09.136347+00	Crea un'attività di analisi quando si perde un'opportunità.	\N	t	Opportunità persa → analisi	{"type": "field.changed", "field": "stage", "objectKey": "opportunity"}	2026-12-26 20:24:09.136354+00
342e9eb5-77aa-4926-9eb7-3f33519c7a67	[{"to": "{{record.email}}", "type": "send_email", "subject": "Benvenuto", "template": "welcome"}, {"type": "create_task", "title": "Primo contatto con {{record.firstName}}", "delayHours": 24}]	{"all": [{"op": "is_set", "field": "email"}]}	2026-12-26 20:24:09.145664+00	Invia email di benvenuto ai nuovi contatti con indirizzo email.	\N	t	Benvenuto nuovo contatto	{"type": "record.created", "objectKey": "contact"}	2026-12-26 20:24:09.145676+00
cb50293c-d84c-4d14-b0a5-0dce22015089	[{"type": "create_reminder", "title": "Verifica pagamento {{record.number}}", "dueField": "dueDate", "_objectKey": "invoice"}]	{"all": [{"op": "is_set", "field": "dueDate"}]}	2026-12-26 20:24:09.153881+00	Promemoria di verifica pagamento alla scadenza della fattura.	\N	t	Nuova fattura → reminder pagamento	{"type": "record.created", "objectKey": "invoice"}	2026-12-26 20:24:09.15389+00
\.

ALTER TABLE ONLY public.field_def
    ADD CONSTRAINT field_def_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.object_type
    ADD CONSTRAINT object_type_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.page
    ADD CONSTRAINT page_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.pdf_template
    ADD CONSTRAINT pdf_template_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.record
    ADD CONSTRAINT record_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.report
    ADD CONSTRAINT report_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.role
    ADD CONSTRAINT role_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.object_type
    ADD CONSTRAINT uk7ho3ld6389k0w8t5ffumc3tx UNIQUE (key);

ALTER TABLE ONLY public.page
    ADD CONSTRAINT ukb7d8p041yw8misgjdy7sn8h03 UNIQUE (key);

ALTER TABLE ONLY public.role
    ADD CONSTRAINT ukkl5s9p0lhxay2lygyos96vo8d UNIQUE (key);

ALTER TABLE ONLY public.pdf_template
    ADD CONSTRAINT uklfgrfv1ap55wlnowwlhd2wdx5 UNIQUE (key);

ALTER TABLE ONLY public.field_def
    ADD CONSTRAINT ukllqie57gflpaf5mpyc99967km UNIQUE (object_type_id, key);

ALTER TABLE ONLY public.user_preference
    ADD CONSTRAINT user_preference_pkey PRIMARY KEY (user_id);

ALTER TABLE ONLY public.workflow
    ADD CONSTRAINT workflow_pkey PRIMARY KEY (id);

CREATE INDEX idx_record_data_fts ON public.record USING gin (to_tsvector('italian'::regconfig, data));

CREATE INDEX idx_record_data_gin ON public.record USING gin (data jsonb_path_ops);

CREATE INDEX idx_record_object_type_owner ON public.record USING btree (object_type_id, owner_id);

CREATE INDEX idx_record_object_type_status ON public.record USING btree (object_type_id, status);

CREATE INDEX idx_record_title ON public.record USING btree (title);

CREATE INDEX idx_record_title_trgm ON public.record USING gin (title public.gin_trgm_ops);

CREATE INDEX idx_record_type_created ON public.record USING btree (object_type_id, created_at);

ALTER TABLE ONLY public.record
    ADD CONSTRAINT fk17vw9jyy2yn5w3hu6x5231aq9 FOREIGN KEY (object_type_id) REFERENCES public.object_type(id);

ALTER TABLE ONLY public.field_def
    ADD CONSTRAINT fk21wj7s63ae3geknen07kotvjl FOREIGN KEY (object_type_id) REFERENCES public.object_type(id);

ALTER TABLE ONLY public.page
    ADD CONSTRAINT fk78ttf3r3ot4wnpfi22naq05bi FOREIGN KEY (object_type_id) REFERENCES public.object_type(id);
