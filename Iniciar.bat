@echo off
title CS PROYECTO

if not exist cliente\bin mkdir cliente\bin

echo Compilando...
javac -encoding UTF-8 -cp "cliente\lib\*" -d cliente\bin cliente\src\code\*.java cliente\src\code\cypher\*.java cliente\src\code\ui\*.java cliente\src\code\ui\components\*.java cliente\src\code\service\*.java

if errorlevel 1 (
    echo.
    echo Error al compilar.
    pause
    exit /b 1
)

echo.
echo Ejecutando programa...
echo.

start "" javaw -cp "cliente\bin;cliente\lib\*" ui.Prueba