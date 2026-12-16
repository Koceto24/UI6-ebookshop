-- UI 5 -> UI 6. Изпълнява се РЪЧНО само на избран от вас учебен SQL Server.
-- Не изтрива база, таблица или записи и не презаписва съществуващи ID.
-- Точни типове от UI 5: int PK без IDENTITY, varchar(50), varchar(50), float, int.
-- Cyrillic collation запазва българския текст при изисквания тип varchar(50).
USE [master];
GO
IF DB_ID(N'ebookshop') IS NULL
BEGIN
    EXEC(N'CREATE DATABASE [ebookshop] COLLATE Cyrillic_General_100_CI_AS');
END;
GO
USE [ebookshop];
GO
SET NOCOUNT ON;
SET XACT_ABORT ON;

BEGIN TRY
    BEGIN TRANSACTION;
    IF OBJECT_ID(N'dbo.books', N'U') IS NULL
    BEGIN
        IF OBJECT_ID(N'dbo.books') IS NOT NULL
            THROW 50001, N'Обект dbo.books вече съществува, но не е таблица. Няма направени промени.', 1;

        CREATE TABLE dbo.books (
            id int NOT NULL,
            title varchar(50) COLLATE Cyrillic_General_100_CI_AS NULL,
            author varchar(50) COLLATE Cyrillic_General_100_CI_AS NULL,
            price float NULL,
            qty int NULL,
            CONSTRAINT PK_books PRIMARY KEY (id)
        );
    END;

    -- Съществуваща различна схема не се ALTER-ва автоматично.
    IF (SELECT COUNT(*) FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.books')) <> 5
       OR EXISTS (
           SELECT 1
           FROM (VALUES
               (N'id', N'int', 4, 0),
               (N'title', N'varchar', 50, 1),
               (N'author', N'varchar', 50, 1),
               (N'price', N'float', 8, 1),
               (N'qty', N'int', 4, 1)
           ) AS expected(column_name, type_name, max_length, is_nullable)
           LEFT JOIN sys.columns AS c ON c.object_id = OBJECT_ID(N'dbo.books') AND c.name = expected.column_name
           WHERE c.column_id IS NULL
              OR TYPE_NAME(c.system_type_id) <> expected.type_name
              OR c.user_type_id <> c.system_type_id
              OR c.max_length <> expected.max_length
              OR c.is_nullable <> expected.is_nullable
              OR c.is_identity = 1
              OR c.is_computed = 1
       )
        THROW 50002, N'dbo.books не съвпада със схемата на UI 5. Скриптът не променя съществуващата таблица.', 1;

    IF NOT EXISTS (
        SELECT 1 FROM sys.indexes AS i
        WHERE i.object_id = OBJECT_ID(N'dbo.books') AND i.is_primary_key = 1
          AND (SELECT COUNT(*) FROM sys.index_columns AS ic
               WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.key_ordinal > 0) = 1
          AND EXISTS (SELECT 1 FROM sys.index_columns AS ic
                      JOIN sys.columns AS c ON c.object_id = ic.object_id AND c.column_id = ic.column_id
                      WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.key_ordinal = 1 AND c.name = N'id')
    )
        THROW 50003, N'Първичният ключ на dbo.books трябва да е само id. Не е правена автоматична промяна.', 1;

    IF EXISTS (SELECT 1 FROM sys.columns
               WHERE object_id = OBJECT_ID(N'dbo.books') AND name IN (N'title', N'author')
                 AND ISNULL(CONVERT(int, COLLATIONPROPERTY(collation_name, 'CodePage')), 0) <> 1251)
        THROW 50004, N'title/author трябва да използват кирилица (code page 1251). Изберете отделна учебна база; съществуващата collation не се променя.', 1;

    -- Примерните четири реда от UI 5, стр. 11-12. Добавят се само липсващите ID.
    -- UPDLOCK/HOLDLOCK предотвратяват конкуриращи се повторни INSERT-и.
    INSERT INTO dbo.books (id, title, author, price, qty)
    SELECT sample.id, sample.title, sample.author, sample.price, sample.qty
    FROM (VALUES
        (3001, N'Книга 1', N'Автор 1', CONVERT(float, 11.11), CONVERT(int, 11)),
        (3002, N'Книга 2', N'Автор 2', CONVERT(float, 22.22), CONVERT(int, 22)),
        (3003, N'Книга 3', N'Автор 3', CONVERT(float, 33.33), CONVERT(int, 33)),
        (3004, N'Книга 4', N'Автор 4', CONVERT(float, NULL), CONVERT(int, NULL))
    ) AS sample(id, title, author, price, qty)
    WHERE NOT EXISTS (SELECT 1 FROM dbo.books AS existing WITH (UPDLOCK, HOLDLOCK) WHERE existing.id = sample.id);

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF XACT_STATE() <> 0 ROLLBACK TRANSACTION;
    THROW;
END CATCH;
GO
SELECT id, title, author, price, qty FROM dbo.books ORDER BY id;
