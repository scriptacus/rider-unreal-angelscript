package com.scriptacus.riderunrealangelscript.toolwindow.actions

import com.intellij.testFramework.UsefulTestCase

class AngelScriptClassTemplateTest : UsefulTestCase() {
    fun testActorParentUsesActorPrefixAndFilenameMatchesClass() {
        val className = AngelScriptClassTemplate.className("playerPawn", "AActor")

        assertEquals("APlayerPawn", className)
        assertEquals("APlayerPawn.as", AngelScriptClassTemplate.fileName(className!!))
        assertEquals(
            "UCLASS()\nclass APlayerPawn : AActor\n{\n}\n",
            AngelScriptClassTemplate.source(className, "AActor")
        )
    }

    fun testObjectParentUsesUObjectPrefixAndStripsExistingPrefix() {
        assertEquals("UHealthComponent", AngelScriptClassTemplate.className("AHealthComponent.as", "UActorComponent"))
    }

    fun testNamesMustBeValidIdentifiers() {
        assertNull(AngelScriptClassTemplate.className("bad class", "AActor"))
        assertNull(AngelScriptClassTemplate.className("", "AActor"))
        assertNull(AngelScriptClassTemplate.className("Vector", "FVector"))
    }

    fun testParentSupportsNamespacedUnrealClasses() {
        assertTrue(AngelScriptClassTemplate.isValidParentClass("Gameplay::AActor"))
        assertFalse(AngelScriptClassTemplate.isValidParentClass("FVector"))
        assertFalse(AngelScriptClassTemplate.isValidParentClass("Gameplay::Invalid-Name"))
    }
}
