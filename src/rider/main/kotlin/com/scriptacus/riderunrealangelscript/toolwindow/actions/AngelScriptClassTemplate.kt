package com.scriptacus.riderunrealangelscript.toolwindow.actions

import com.scriptacus.riderunrealangelscript.services.AngelScriptApiService

object AngelScriptClassTemplate {
    val popularParentClasses = listOf(
        "AActor",
        "ACharacter",
        "APawn",
        "APlayerController",
        "AGameModeBase",
        "UObject",
        "UActorComponent",
        "USceneComponent",
        "UUserWidget",
        "UDataAsset",
        "UGameInstanceSubsystem",
        "UWorldSubsystem",
        "ULocalPlayerSubsystem"
    )

    val fallbackParentClasses = popularParentClasses + "APlayerState"

    fun className(name: String, parentClass: String): String? {
        if (!isValidParentClass(parentClass)) {
            return null
        }

        var unprefixedName = name.trim()
            .removeSuffix(".as")
            .removeSuffix(".ash")
        if (unprefixedName.startsWith('A') || unprefixedName.startsWith('U')) {
            unprefixedName = unprefixedName.drop(1)
        }

        if (!unprefixedName.matches(Regex("[A-Za-z_][A-Za-z0-9_]*"))) {
            return null
        }

        unprefixedName = unprefixedName.replaceFirstChar { it.uppercase() }
        val parentType = parentClass.trim().substringAfterLast("::")
        val prefix = if (parentType.startsWith('A')) 'A' else 'U'
        return "$prefix$unprefixedName"
    }

    fun source(className: String, parentClass: String): String =
        "UCLASS()\nclass $className : $parentClass\n{\n}\n"

    fun fileName(className: String): String = "$className.as"

    fun visibleParentClasses(
        parentClasses: Collection<AngelScriptApiService.ParentClass>,
        search: String
    ): List<AngelScriptApiService.ParentClass> {
        val filter = search.trim()
        return if (filter.isEmpty()) {
            parentClasses
                .filter { it.name in popularParentClasses }
                .sortedBy { popularParentClasses.indexOf(it.name) }
        } else {
            parentClasses
                .filter {
                    it.name.contains(filter, ignoreCase = true) ||
                        it.supertype.contains(filter, ignoreCase = true)
                }
                .sortedBy { it.name }
        }
    }

    fun isValidParentClass(parentClass: String): Boolean {
        val parts = parentClass.trim().split("::")
        if (parts.isEmpty() || parts.any { !it.matches(Regex("[A-Za-z_][A-Za-z0-9_]*")) }) {
            return false
        }

        val typeName = parts.last()
        return typeName.length > 1 && (typeName.startsWith('A') || typeName.startsWith('U'))
    }
}
